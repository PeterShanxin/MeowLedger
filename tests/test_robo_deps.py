"""Regression tests for bounded, verified test-dependency downloads."""
from hashlib import sha256
from pathlib import Path
import subprocess
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch

import robo_deps


class DownloadTests(unittest.TestCase):
    def setUp(self):
        self.directory = TemporaryDirectory()
        self.addCleanup(self.directory.cleanup)
        self.cache = Path(self.directory.name)
        self.patcher = patch.object(robo_deps, "cache", self.cache)
        self.patcher.start()
        self.addCleanup(self.patcher.stop)
        self.payload = b"fixture"
        self.line = (sha256(self.payload).hexdigest() +
                     " https://repo.maven.apache.org/maven2/fixture/fixture.jar")

    def test_download_has_hard_deadline_and_reuses_verified_cache(self):
        def download(args, *, check, timeout):
            self.assertTrue(check)
            self.assertGreater(timeout, 0)
            self.assertLessEqual(timeout, 240)
            self.assertIn("--retry-max-time", args)
            Path(args[-1]).write_bytes(self.payload)

        with patch.object(robo_deps.subprocess, "run", side_effect=download) as run:
            self.assertEqual(robo_deps.fetch(self.line).read_bytes(), self.payload)
            self.assertEqual(robo_deps.fetch(self.line).read_bytes(), self.payload)
            run.assert_called_once()

    def test_stalled_download_fails_and_removes_partial_file(self):
        def stalled(args, *, check, timeout):
            Path(args[-1]).write_bytes(b"incomplete")
            raise subprocess.TimeoutExpired(args, timeout)

        with patch.object(robo_deps.subprocess, "run", side_effect=stalled):
            with self.assertRaisesRegex(RuntimeError, "fixture.jar.*timed out"):
                robo_deps.fetch(self.line)
        self.assertFalse((self.cache / "fixture.part").exists())
        self.assertFalse((self.cache / "fixture.jar").exists())

    def test_http_failure_names_artifact_and_does_not_keep_partial(self):
        def refused(args, *, check, timeout):
            Path(args[-1]).write_bytes(b"incomplete")
            raise subprocess.CalledProcessError(22, args)

        with patch.object(robo_deps.subprocess, "run", side_effect=refused):
            with self.assertRaisesRegex(RuntimeError, "fixture.jar.*curl exit 22"):
                robo_deps.fetch(self.line)
        self.assertFalse((self.cache / "fixture.part").exists())
        self.assertFalse((self.cache / "fixture.jar").exists())

    def test_bad_hash_never_installs_archive(self):
        def wrong(args, *, check, timeout):
            Path(args[-1]).write_bytes(b"wrong")
        with patch.object(robo_deps.subprocess, "run", side_effect=wrong):
            with self.assertRaisesRegex(ValueError, "Checksum mismatch"):
                robo_deps.fetch(self.line)
        self.assertFalse((self.cache / "fixture.part").exists())
        self.assertFalse((self.cache / "fixture.jar").exists())


if __name__ == "__main__":
    unittest.main()
