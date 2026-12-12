import os
import tempfile
import unittest

from check_android_test_results import main

PASS_XML = """<?xml version="1.0" encoding="UTF-8"?>
<testsuite name="com.example.SomeTest" tests="3" failures="0" errors="0" time="1.5">
  <testcase name="a" classname="com.example.SomeTest" time="0.5"/>
  <testcase name="b" classname="com.example.SomeTest" time="0.5"/>
  <testcase name="c" classname="com.example.SomeTest" time="0.5"/>
</testsuite>
"""

CRASH_XML = """<?xml version="1.0" encoding="UTF-8"?>
<testsuite name="android-test" tests="1" failures="1" errors="0" time="0.0">
  <testcase name="testRunFailed" classname="android-test" time="0.0">
    <failure>Instrumentation run failed due to Process crashed.</failure>
  </testcase>
</testsuite>
"""

ENTITY_XML = (
    '<?xml version="1.0"?>\n'
    '<!DOCTYPE lolz [<!ENTITY lol "lol">]>\n'
    '<testsuite name="x" tests="1" failures="0" errors="0"/>\n'
)


class CheckAndroidTestResultsTest(unittest.TestCase):
    def _dir(self, content):
        d = tempfile.mkdtemp()
        with open(os.path.join(d, "TEST-sample.xml"), "w") as handle:
            handle.write(content)
        return d

    def test_passes_when_the_floor_is_met(self):
        self.assertEqual(0, main(["--dir", self._dir(PASS_XML), "--min-tests", "3"]))

    def test_fails_below_the_floor(self):
        self.assertEqual(1, main(["--dir", self._dir(PASS_XML), "--min-tests", "4"]))

    def test_fails_on_a_crashed_run_even_though_the_count_is_one(self):
        self.assertEqual(1, main(["--dir", self._dir(CRASH_XML), "--min-tests", "0"]))

    def test_fails_when_no_report_exists(self):
        self.assertEqual(1, main(["--dir", tempfile.mkdtemp(), "--min-tests", "1"]))

    def test_allow_missing_is_opt_in(self):
        self.assertEqual(0, main(["--dir", tempfile.mkdtemp(), "--allow-missing"]))

    def test_refuses_a_report_that_declares_entities(self):
        with self.assertRaises(ValueError):
            main(["--dir", self._dir(ENTITY_XML), "--min-tests", "1"])


if __name__ == "__main__":
    unittest.main()
