---------------------------- MODULE MessageLoading ----------------------------
\* Design check for the message-loading redesign (docs/plans/2026-12-19-message-loading.md).
\* Client-side transcript protocol only: one keyed log, several racing sources,
\* generation fences, a derived unread badge. No content, no UI, no transport.
\*
\* Modelled honestly WITHOUT the protections the design hopes has:
\* - reads are abstract tokens resolving whenever the scheduler likes, and they
\*   SURVIVE a session switch (the fence is the only thing rejecting them);
\* - a Mutation flag lets a cfg drop the generation guard and turn the badge
\*   into today's accumulating counter - TLC must scream in that cfg.
EXTENDS Naturals, FiniteSets

CONSTANTS Top,          \* max rows the server ever holds (keys 1..Top)
          PageSize,     \* keys per page
          MaxInflight,  \* concurrent reads allowed
          MaxGen,       \* session switches allowed (gen < MaxGen)
          Mutation      \* TRUE = sabotage: no fence, accumulating badge

VARIABLES
    \* rows: the keyed transcript. Each row: [key |-> k, origin |-> "prov"/"auth", gen |-> g].
    \* "prov" = provisional (WS delivery / cache tier), "auth" = authoritative (REST read).
    rows,
    serverTop,   \* newest key the server holds
    gen,         \* current conversation generation (session identity)
    following,   \* reader pinned to the bottom
    lastSeen,    \* key of the last message the reader had on screen (0 = none)
    badge,       \* displayed unread count
    inflight     \* reads in flight: [gen |-> g, kind |-> "first"/"older"/"catchup"]

vars == <<rows, serverTop, gen, following, lastSeen, badge, inflight>>

LoadedKeys == {r.key : r \in rows}
MaxLoaded   == IF rows = {} THEN 0 ELSE CHOOSE k \in LoadedKeys : \A j \in LoadedKeys : j <= k
MinLoaded   == IF rows = {} THEN Top + 1 ELSE CHOOSE k \in LoadedKeys : \A j \in LoadedKeys : j >= k

CatchUpPage  == {k \in (MaxLoaded + 1)..serverTop : TRUE}
NewestPage   == {k \in 1..serverTop : k > serverTop - PageSize}
\* A read over existing rows fetches the contiguous newer span (seam rule D1:
\* fetch from the current edge, never straddle a gap).
FirstPage    == IF rows = {} THEN NewestPage ELSE CatchUpPage
OlderPage    == {k \in 1..(MinLoaded - 1) : k > (MinLoaded - 1) - PageSize}

\* ---- server + live stream -----------------------------------------------------

\* Environment: a new message exists server-side. The client does not
\* necessarily learn of it (WS may be down) - that is what catch-up is for.
ServerAppend ==
    /\ serverTop < Top
    /\ serverTop' = serverTop + 1
    /\ UNCHANGED <<rows, gen, following, lastSeen, badge, inflight>>

\* WS delivers the NEXT key in order to a log that already exists (a fresh
\* client learns history through the first read / resume snapshot, not raw WS).
\* Delivered rows are provisional. Away readers count it unread - once.
WsDeliver ==
    /\ rows # {}
    /\ serverTop = MaxLoaded + 1
    /\ rows'    = rows \union {[key |-> serverTop, origin |-> "prov", gen |-> gen]}
    /\ badge'   = IF following THEN 0
                  ELSE Cardinality({k \in LoadedKeys' : k > lastSeen})
    /\ lastSeen'= IF following THEN serverTop ELSE lastSeen
    /\ UNCHANGED <<serverTop, gen, following, inflight>>

\* ---- reads --------------------------------------------------------------------

Start(kind) ==
    /\ Cardinality(inflight) < MaxInflight
    /\ inflight' = inflight \union {[gen |-> gen, kind |-> kind]}
    /\ UNCHANGED <<rows, serverTop, gen, following, lastSeen, badge>>

StartFirst   == Start("first")   /\ FirstPage # {}
StartOlder   == Start("older")   /\ rows # {} /\ MinLoaded > 1
StartCatchUp == Start("catchup") /\ CatchUpPage # {}

\* The fence: a resolved read applies only if minted for the current session.
\* Reads survive a session switch; the fence is the only thing rejecting them.
\* Mutation = TRUE deliberately drops this guard.
Fenced(tok) == (tok.gen = gen) \/ Mutation = TRUE

\* Authoritative rows replace provisional rows with the same key (D3).
Replace(page, g) ==
    {r \in rows : ~(r.key \in page /\ r.origin = "prov")}
        \union {[key |-> k, origin |-> "auth", gen |-> g] : k \in page}

ResolveFirst(tok) ==
    /\ tok \in inflight /\ tok.kind = "first" /\ Fenced(tok)
    /\ FirstPage # {}
    /\ rows'     = Replace(FirstPage, tok.gen)
    /\ lastSeen' = IF following THEN serverTop ELSE lastSeen
    /\ badge'    = IF following THEN 0
                   ELSE Cardinality({k \in LoadedKeys' : k > lastSeen})
    /\ inflight' = inflight \ {tok}
    /\ UNCHANGED <<serverTop, gen, following>>

\* Older history. Base: derived, and older rows sit behind lastSeen, so the
\* badge cannot move. Mutation: today's bug - the accumulating counter treats
\* every prepended row as unseen.
ResolveOlder(tok) ==
    /\ tok \in inflight /\ tok.kind = "older" /\ Fenced(tok)
    /\ OlderPage # {}
    /\ rows'   = Replace(OlderPage, tok.gen)
    /\ badge'  = IF Mutation THEN badge + Cardinality(OlderPage)
                 ELSE IF following THEN 0
                 ELSE Cardinality({k \in LoadedKeys' : k > lastSeen})
    /\ inflight' = inflight \ {tok}
    /\ UNCHANGED <<serverTop, gen, following, lastSeen>>

\* Catch-up after being away (reconnect / poll fallback): every row newer than
\* lastSeen is genuinely unread. Delivered keys are already loaded, so no
\* double counting is possible.
ResolveCatchUp(tok) ==
    /\ tok \in inflight /\ tok.kind = "catchup" /\ Fenced(tok)
    /\ CatchUpPage # {}
    /\ rows'     = Replace(CatchUpPage, tok.gen)
    /\ badge'    = IF following THEN 0
                   ELSE Cardinality({k \in LoadedKeys' : k > lastSeen})
    /\ lastSeen' = IF following THEN serverTop ELSE lastSeen
    /\ inflight' = inflight \ {tok}
    /\ UNCHANGED <<serverTop, gen, following>>

Resolve(tok) ==
      ResolveFirst(tok) \/ ResolveOlder(tok) \/ ResolveCatchUp(tok)

\* The design retires reads minted for a session the user has left.
DropStale ==
    /\ \E tok \in inflight : tok.gen # gen
    /\ inflight' = {tok \in inflight : tok.gen = gen}
    /\ UNCHANGED <<rows, serverTop, gen, following, lastSeen, badge>>

\* ---- reader + session ---------------------------------------------------------

ReachBottom ==
    /\ ~following /\ rows # {}
    /\ following' = TRUE
    /\ lastSeen'  = MaxLoaded
    /\ badge'     = 0
    /\ UNCHANGED <<rows, serverTop, gen, inflight>>

ScrollUp ==
    /\ following /\ rows # {}
    /\ following' = FALSE
    /\ lastSeen'  = MaxLoaded
    /\ UNCHANGED <<rows, serverTop, gen, badge, inflight>>

\* A session switch retires the transcript but NOT the in-flight reads - the
\* fence must reject them. serverTop resets: a different server-side lineage.
SessionSwitch ==
    /\ gen < MaxGen
    /\ gen'        = gen + 1
    /\ rows'       = {}
    /\ serverTop'  = 0
    /\ following'  = TRUE
    /\ lastSeen'   = 0
    /\ badge'      = 0
    /\ UNCHANGED inflight

Next ==
    \/ ServerAppend \/ WsDeliver
    \/ SessionSwitch
    \/ ReachBottom \/ ScrollUp
    \/ \E tok \in inflight : Resolve(tok)
    \/ DropStale
    \/ StartFirst \/ StartOlder \/ StartCatchUp

Init ==
    /\ rows      = {}
    /\ serverTop = 0
    /\ gen       = 0
    /\ following = TRUE
    /\ lastSeen  = 0
    /\ badge     = 0
    /\ inflight  = {}

Spec == Init /\ [][Next]_vars

\* ---- invariants ---------------------------------------------------------------

\* One row per key.
NoDuplicateKeys ==
    \A r \in rows : \A q \in rows : r.key = q.key => r = q

\* Provisional and authoritative never coexist for the same key.
AuthSupersedesProv ==
    \A r \in rows : r.origin = "prov" =>
        \A q \in rows : q.key = r.key => q.origin = "prov"

\* Every row belongs to the current session.
FencedGeneration == \A r \in rows : r.gen = gen

\* The loaded span is contiguous (edge-key continuity).
NoGaps ==
    \A i \in LoadedKeys : \A j \in LoadedKeys : i <= j =>
        \A m \in i..j : m \in LoadedKeys

\* The client never holds keys the server does not.
LoadedBelowServerTop == \A k \in LoadedKeys : k <= serverTop

\* The badge equals the derived unread: rows newer than the last-seen key.
BadgeCorrect == badge = Cardinality({k \in LoadedKeys : k > lastSeen})

Inv ==
    /\ NoDuplicateKeys
    /\ AuthSupersedesProv
    /\ FencedGeneration
    /\ NoGaps
    /\ LoadedBelowServerTop
    /\ BadgeCorrect

=============================================================================
