package com.m57.hermescontrol.data.ws

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProjectTreeDecoderTest {
    @Test
    fun `decodeTree parses server projects with ordering counts shelf and paging`() {
        val raw =
            """
            {
              "projects": [
                {
                  "id": "p-1",
                  "label": "Hermes",
                  "path": "/work/hermes",
                  "color": "blue",
                  "icon": "rocket",
                  "isAuto": false,
                  "isNoProject": false,
                  "folders": ["/work/hermes"],
                  "sessionCount": 7,
                  "lastActive": 1730000000.5,
                  "totalTokens": 1234,
                  "totalCostUsd": 1.25,
                  "repos": [
                    {
                      "id": "r-1",
                      "label": "hermes",
                      "path": "/work/hermes",
                      "sessionCount": 5,
                      "groups": [
                        {
                          "id": "g-1",
                          "label": "main",
                          "path": "/work/hermes",
                          "isMain": true,
                          "isKanban": false,
                          "isGit": true,
                          "sessionCount": 5,
                          "sessions": []
                        }
                      ]
                    }
                  ],
                  "previewSessions": [
                    {
                      "id": "s-1",
                      "title": "Fix rail",
                      "preview": "working",
                      "source": "web",
                      "model": "deepseek",
                      "started_at": 1729990000.0,
                      "ended_at": null,
                      "last_active": 1730000000.5,
                      "message_count": 12,
                      "tool_call_count": 3,
                      "input_tokens": 100,
                      "output_tokens": 200,
                      "is_active": true,
                      "cwd": "/work/hermes",
                      "git_branch": "feat/projects-rail",
                      "git_repo_root": "/work/hermes",
                      "project_id": "p-1",
                      "parent_session_id": null,
                      "pinned": true,
                      "unread": false,
                      "archived": false,
                      "actual_cost_usd": 0.5,
                      "estimated_cost_usd": 0.4,
                      "handoff_platform": null,
                      "handoff_state": null,
                      "_lineage_root_id": "s-1",
                      "_lineage_ids": ["s-1"],
                      "continuation_kind": null,
                      "profile": "default",
                      "unknown_extra": "ignored"
                    }
                  ],
                  "sessionIds": ["s-1", "s-2"],
                  "hasMore": true,
                  "nextCursor": "cursor-1",
                  "shelfSessions": [
                    {
                      "id": "s-2",
                      "title": "Pinned older",
                      "pinned": true,
                      "last_active": 1729900000.0
                    }
                  ]
                },
                {
                  "id": "__no_project__",
                  "label": "Home",
                  "isAuto": false,
                  "isNoProject": true,
                  "sessionCount": 0,
                  "lastActive": 0.0,
                  "totalTokens": 0,
                  "totalCostUsd": 0.0,
                  "repos": [],
                  "previewSessions": [],
                  "sessionIds": [],
                  "hasMore": null,
                  "nextCursor": null,
                  "shelfSessions": []
                }
              ],
              "active_id": "p-1",
              "scoped_session_ids": ["s-1", "s-2"]
            }
            """.trimIndent()

        val tree = ProjectTreeDecoder.decodeTree(raw)

        assertEquals("p-1", tree.activeId)
        assertEquals(listOf("s-1", "s-2"), tree.scopedSessionIds)
        assertEquals(2, tree.projects.size)

        val project = tree.projects.first()
        assertEquals("p-1", project.id)
        assertEquals("Hermes", project.label)
        assertEquals("blue", project.color)
        assertEquals("rocket", project.icon)
        assertEquals(7, project.sessionCount)
        assertEquals(1234, project.totalTokens)
        assertEquals(1.25, project.totalCostUsd)
        assertEquals(listOf("/work/hermes"), project.folders)

        val repo = project.repos.single()
        assertEquals("r-1", repo.id)
        val lane = repo.groups.single()
        assertEquals("g-1", lane.id)
        assertTrue(lane.isMain)
        assertTrue(lane.isGit)
        assertEquals(5, lane.sessionCount)

        val session = project.previewSessions.single()
        assertEquals("s-1", session.id)
        assertEquals("Fix rail", session.title)
        assertEquals(12, session.messageCount)
        assertTrue(session.isActive)
        assertTrue(session.pinned == true)
        assertEquals("s-1", session.lineageRootId)
        assertEquals(listOf("s-1"), session.lineageIds)
        assertEquals("default", session.profile)

        assertEquals(listOf("s-1", "s-2"), project.sessionIds)
        assertTrue(project.hasMore == true)
        assertEquals("cursor-1", project.nextCursor)
        assertEquals("s-2", project.shelfSessions?.single()?.id)

        val home = tree.projects.last()
        assertTrue(home.isNoProject)
        assertNull(home.hasMore)
    }

    @Test
    fun `decodeTree parses a branch session first message as text`() {
        val raw =
            """
            {
              "projects": [
                {
                  "id": "p-1",
                  "label": "Hermes",
                  "isAuto": false,
                  "isNoProject": false,
                  "sessionCount": 1,
                  "lastActive": 1.0,
                  "totalTokens": 0,
                  "totalCostUsd": 0.0,
                  "repos": [],
                  "previewSessions": [
                    {
                      "id": "s-branch",
                      "first_branch_message": "2026 branch prompt"
                    }
                  ],
                  "sessionIds": ["s-branch"],
                  "hasMore": false,
                  "nextCursor": null,
                  "shelfSessions": []
                }
              ],
              "active_id": "p-1",
              "scoped_session_ids": ["s-branch"]
            }
            """.trimIndent()

        val session =
            ProjectTreeDecoder.decodeTree(raw).projects.single().previewSessions.single()

        assertEquals("2026 branch prompt", session.firstBranchMessage.toString())
    }

    @Test
    fun `decodeTree accepts an empty tree`() {
        val tree = ProjectTreeDecoder.decodeTree("""{"projects":[],"active_id":null,"scoped_session_ids":[]}""")

        assertTrue(tree.projects.isEmpty())
        assertNull(tree.activeId)
        assertTrue(tree.scopedSessionIds.isEmpty())
    }

    @Test
    fun `decodeTree rejects a malformed required project field`() {
        val raw =
            """
            {
              "projects": [
                {
                  "label": "Missing id",
                  "isAuto": false,
                  "isNoProject": false,
                  "sessionCount": 0,
                  "lastActive": 0.0,
                  "totalTokens": 0,
                  "totalCostUsd": 0.0,
                  "repos": [],
                  "previewSessions": [],
                  "sessionIds": []
                }
              ],
              "active_id": null,
              "scoped_session_ids": []
            }
            """.trimIndent()

        assertFailsWith<Exception> { ProjectTreeDecoder.decodeTree(raw) }
    }

    @Test
    fun `decodeProjectSessions returns hydrated lane rows`() {
        val raw =
            """
            {
              "project": {
                "id": "p-1",
                "label": "Hermes",
                "isAuto": false,
                "isNoProject": false,
                "sessionCount": 2,
                "lastActive": 1.0,
                "totalTokens": 0,
                "totalCostUsd": 0.0,
                "repos": [
                  {
                    "id": "r-1",
                    "label": "hermes",
                    "sessionCount": 2,
                    "groups": [
                      {
                        "id": "g-1",
                        "label": "main",
                        "isMain": true,
                        "isKanban": false,
                        "isGit": true,
                        "sessionCount": 2,
                        "sessions": [
                          {"id": "s-1", "pinned": false},
                          {"id": "s-2", "pinned": true}
                        ]
                      }
                    ]
                  }
                ],
                "previewSessions": [],
                "sessionIds": ["s-1", "s-2"],
                "hasMore": false,
                "nextCursor": null,
                "shelfSessions": []
              }
            }
            """.trimIndent()

        val project = ProjectTreeDecoder.decodeProject(raw)

        assertNotNull(project)
        assertEquals(listOf("s-1", "s-2"), project.repos.single().groups.single().sessions.map { it.id })
        assertTrue(project.repos.single().groups.single().sessions.last().pinned == true)
        assertTrue(project.hasMore == false)
        assertNull(project.nextCursor)
    }

    @Test
    fun `decodeProject returns null when the project is absent`() {
        assertNull(ProjectTreeDecoder.decodeProject("""{"project":null}"""))
    }
}
