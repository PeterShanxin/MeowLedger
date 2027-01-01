"""Acquire test-only archives under .tools. Verify bytes before extracting classes."""
from concurrent.futures import ThreadPoolExecutor, as_completed
from hashlib import sha256
from pathlib import Path
import subprocess
from zipfile import ZipFile

tests = Path(__file__).resolve().parent
cache = tests.parent / ".tools/robo"
cache.mkdir(parents=True, exist_ok=True)


def fetch(line):
    digest, url = line.split()
    if not url.startswith(("https://repo.maven.apache.org/maven2/",
                           "https://dl.google.com/dl/android/maven2/")):
        raise ValueError("Unrecognized test dependency source")
    dest = cache / url.rsplit("/", 1)[1]
    tmp = dest.with_suffix(".part")
    path = dest
    if not dest.exists():
        try:
            # curl's per-attempt limit does not bound a server's Retry-After.
            subprocess.run(["curl", "--proto", "=https", "--proto-redir", "=https",
                            "-fsSL", "--connect-timeout", "15", "--max-time", "200",
                            "--retry", "2", "--retry-max-time", "90",
                            url, "-o", str(tmp)], check=True, timeout=240)
        except (subprocess.TimeoutExpired, subprocess.CalledProcessError) as error:
            tmp.unlink(missing_ok=True)
            reason = ("timed out" if isinstance(error, subprocess.TimeoutExpired)
                      else f"curl exit {error.returncode}")
            raise RuntimeError(f"{dest.name}: download {reason}") from error
        path = tmp
    with path.open("rb") as f:
        result = sha256()
        for chunk in iter(lambda: f.read(1024 * 1024), b""):
            result.update(chunk)
    if result.hexdigest() != digest:
        if path == tmp:
            tmp.unlink(missing_ok=True)
        raise ValueError("Checksum mismatch for " + dest.name)
    if path == tmp:
        tmp.replace(dest)
    if dest.suffix == ".aar":
        with ZipFile(dest) as bundle:
            dest.with_suffix(".jar").write_bytes(bundle.read("classes.jar"))
    return dest.with_suffix(".jar")


if __name__ == "__main__":
    # Limit load on shared dependency servers and cancel queued work on failure.
    with ThreadPoolExecutor(max_workers=2) as pool:
        futures = [pool.submit(fetch, line)
                   for line in (tests / "robo.sha256").read_text().splitlines()]
        try:
            jars = {future.result() for future in as_completed(futures, timeout=600)}
        finally:
            for future in futures:
                future.cancel()
    if jars != set(cache.glob("*.jar")):
        raise RuntimeError("Use a clean .tools/robo directory")
    print("Verified", len(jars), "test dependencies")
