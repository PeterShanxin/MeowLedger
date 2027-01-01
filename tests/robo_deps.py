"""Acquire test-only archives under .tools. Verify bytes before extracting classes."""
from concurrent.futures import ThreadPoolExecutor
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
        subprocess.run(["curl", "--proto", "=https", "--proto-redir", "=https",
                        "-fsSL", "--max-time", "240", "--retry", "2",
                        url, "-o", str(tmp)], check=True)
        path = tmp
    with path.open("rb") as f:
        result = sha256()
        for chunk in iter(lambda: f.read(1024 * 1024), b""):
            result.update(chunk)
    if result.hexdigest() != digest:
        raise ValueError("Checksum mismatch for " + dest.name)
    if path == tmp:
        tmp.replace(dest)
    if dest.suffix == ".aar":
        with ZipFile(dest) as bundle:
            dest.with_suffix(".jar").write_bytes(bundle.read("classes.jar"))
    return dest.with_suffix(".jar")


if __name__ == "__main__":
    with ThreadPoolExecutor(max_workers=4) as pool:
        jars = set(pool.map(fetch, (tests / "robo.sha256").read_text().splitlines()))
    if jars != set(cache.glob("*.jar")):
        raise RuntimeError("Use a clean .tools/robo directory")
    print("Verified", len(jars), "test dependencies")
