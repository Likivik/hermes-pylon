#!/usr/bin/env python3
"""Tests for check_ws_typed_calls.py."""

from __future__ import annotations

import tempfile
import unittest
from pathlib import Path

import check_ws_typed_calls as guard

HERMES_CLIENT = "shared/src/commonMain/kotlin/com/m57/hermescontrol/data/ws/HermesWsClient.kt"
BILLING = "shared/src/commonMain/kotlin/com/m57/hermescontrol/data/ws/BillingRepository.kt"
VIEW_MODEL = "ui/src/commonMain/kotlin/com/m57/hermescontrol/ui/chat/ChatViewModel.kt"


class CheckWsTypedCallsTest(unittest.TestCase):
    def setUp(self) -> None:
        self._tmp = tempfile.TemporaryDirectory()
        self.root = Path(self._tmp.name)

    def tearDown(self) -> None:
        self._tmp.cleanup()

    def write(self, rel: str, content: str) -> None:
        path = self.root / rel
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content, encoding="utf-8")

    def test_fires_on_hand_built_request(self) -> None:
        self.write(
            BILLING,
            'suspend fun get() = HermesWsClient.request(WsMethods.SUBSCRIPTION_STATE, mapOf("x" to 1))\n',
        )
        self.assertEqual([(BILLING, 1, "SUBSCRIPTION_STATE")], guard.violations(self.root))

    def test_fires_on_multiline_privileged_request(self) -> None:
        self.write(
            VIEW_MODEL,
            "HermesWsClient.privilegedRequest(\n"
            "    method = WsMethods.SUDO_RESPOND,\n"
            "    binding = binding,\n"
            "    params = mapOf(\"password\" to \"x\"),\n"
            ")\n",
        )
        self.assertEqual([(VIEW_MODEL, 1, "SUDO_RESPOND")], guard.violations(self.root))

    def test_fires_on_unqualified_local_request(self) -> None:
        self.write(
            VIEW_MODEL,
            "fun f() = request(\n    WsMethods.PROCESS_KILL,\n    mapOf(\"session_id\" to \"s\"),\n)\n",
        )
        self.assertEqual([(VIEW_MODEL, 1, "PROCESS_KILL")], guard.violations(self.root))

    def test_passes_on_typed_contract_calls(self) -> None:
        self.write(
            BILLING,
            "val result = HermesWsClient.callEndpoint(WsContracts.subscriptionState, ProfileParams())\n"
            "wsClient.edge.request(WsContracts.commandDispatch, CommandDispatchParams(name = \"x\"))\n",
        )
        self.assertEqual([], guard.violations(self.root))

    def test_ignores_comments_and_tests(self) -> None:
        self.write(
            BILLING,
            "// HermesWsClient.request(WsMethods.SUBSCRIPTION_STATE, mapOf())\n"
            "/* HermesWsClient.request(WsMethods.USAGE_BARS) */\n",
        )
        self.write(
            "shared/src/commonTest/kotlin/SomeTest.kt",
            "fun t() = HermesWsClient.request(WsMethods.USAGE_BARS, mapOf())\n",
        )
        self.write(
            "app/src/test/java/SomeTest.kt",
            "fun t() = HermesWsClient.request(WsMethods.USAGE_BARS, mapOf())\n",
        )
        self.assertEqual([], guard.violations(self.root))

    def test_allowlists_only_the_gateway_ping_probe_in_hermes_client(self) -> None:
        self.write(HERMES_CLIENT, "internal fun ping() = request(WsMethods.GATEWAY_PING, timeoutMs = 1)\n")
        self.assertEqual([], guard.violations(self.root))

        self.write(BILLING, "fun ping() = request(WsMethods.GATEWAY_PING)\n")
        self.assertEqual([(BILLING, 1, "GATEWAY_PING")], guard.violations(self.root))

    def test_current_tree_is_clean(self) -> None:
        repo = Path(__file__).resolve().parent.parent
        self.assertEqual([], guard.violations(repo))


if __name__ == "__main__":
    unittest.main()
