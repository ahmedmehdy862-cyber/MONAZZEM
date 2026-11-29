#!/usr/bin/env python3
"""Release completeness check (parity fix 2, option A).

Checks that the public update feed shows a Windows build for the same
versionName as the latest ``focus-v*`` GitHub release, and reports the
result as JSON. The workflow ``release-completeness.yml`` calls this script
and, when the build is missing after the grace period, opens a GitHub issue
(option A, approved 2026-11-29; grace period: 2 hours).

Comparison (all must hold, otherwise the release is incomplete):
  - feed ``versionName`` == expected versionName
  - feed ``windows`` is an object with a non-empty ``downloadUrl`` ending
    in ``.msi``, ``version`` == expected versionName, and ``sizeBytes`` > 0

Grace period: when the build is missing but the release was published less
than ``--grace-hours`` ago, the status is ``grace`` and the script exits 0
(the pipeline may still be publishing). ``--ignore-grace`` skips the grace
period — used when the Windows workflow itself already finished with a
failure, so there is nothing left to wait for.

Exit codes:
  0 - complete, or incomplete but still inside the grace period
  1 - incomplete (Windows build missing, grace expired)
  2 - error (release API or feed unreachable / unparsable)

Test-only overrides (never used by the workflow):
  --feed-file PATH    read the feed JSON from a local file instead of the URL
  --release-json PATH read the release JSON from a local file instead of the API

Usage (CI):
  python3 release_completeness.py --grace-hours 2 \\
      --expected-version "" --dry-run "" --ignore-grace "" \\
      --run-url <url> --out completeness-result.json \\
      --github-output "$GITHUB_OUTPUT"

Stdlib only, plus curl for the feed fetch (present on ubuntu-latest
runners; urllib fallback). No secrets are printed; the result JSON
contains only public data (feed URL, version, release URL, run URL).
"""

import argparse
import http.client
import json
import os
import shutil
import subprocess
import sys
import time
import urllib.error
import urllib.request
from datetime import datetime, timezone

OWNER = "ahmedmehdy862-cyber"
REPO = "MONAZZEM"
FEED_URL = "https://update-site-sigma.vercel.app/api/latest"
RELEASES_URL = f"https://api.github.com/repos/{OWNER}/{REPO}/releases?per_page=20"
LABEL = "release-completeness"


def parse_bool(value, default=False):
    """Parse a loose boolean (workflow inputs render as '', 'true', 'false')."""
    if value is None:
        return default
    text = str(value).strip().lower()
    if text in ("", "false", "0", "no"):
        return False
    if text in ("true", "1", "yes"):
        return True
    return default


def parse_time(value):
    """Parse an ISO-8601 timestamp (GitHub uses trailing 'Z')."""
    if not value:
        return None
    try:
        return datetime.fromisoformat(value.replace("Z", "+00:00"))
    except ValueError:
        return None


def http_get_json(url, token=None, attempts=3):
    """GET JSON with retries on transient failures.

    Retries network errors, truncated reads and 5xx/429 responses. A 4xx
    other than 429 is definitive and raised immediately (e.g. a 403 rate
    limit on unauthenticated calls — in CI the GITHUB_TOKEN is always set,
    so this should not happen there).
    """
    last_error = None
    for attempt in range(1, attempts + 1):
        try:
            request = urllib.request.Request(url, method="GET")
            request.add_header("Accept", "application/vnd.github+json")
            request.add_header("User-Agent", "monazzem-release-completeness")
            if token:
                request.add_header("Authorization", f"Bearer {token}")
            with urllib.request.urlopen(request, timeout=30) as response:
                return json.load(response)
        except (urllib.error.URLError, http.client.HTTPException) as error:
            last_error = error
            if isinstance(error, urllib.error.HTTPError) and error.code != 429 and error.code < 500:
                raise
            if attempt < attempts:
                time.sleep(2 * attempt)
    raise last_error


def fetch_feed(url):
    """Fetch the feed JSON, curl first.

    curl is used for the feed because urllib reads of this endpoint
    truncate intermittently (IncompleteRead at ~8-14 KB of 18 KB: urllib
    0/5 vs curl 5/5 on 2026-11-29, regardless of request headers), while
    curl is reliable — the Windows release workflow uses curl for the same
    feed. Falls back to urllib when curl is unavailable or fails.
    """
    last = "curl not found"
    if shutil.which("curl"):
        try:
            proc = subprocess.run(
                ["curl", "--fail", "--silent", "--show-error", "--max-time", "30", url],
                capture_output=True, timeout=60, check=False)
            if proc.returncode == 0 and proc.stdout:
                return json.loads(proc.stdout.decode("utf-8"))
            last = proc.stderr.decode("utf-8", errors="replace").strip() or (
                f"curl exit {proc.returncode}")
        except OSError as error:
            last = str(error)
    try:
        return http_get_json(url)
    except Exception as error:
        raise RuntimeError(f"feed fetch failed (curl: {last}; urllib: {error})") from error


def fetch_latest_release(token):
    releases = http_get_json(RELEASES_URL, token=token)
    for release in releases:
        tag = release.get("tag_name", "")
        if tag.startswith("focus-v"):
            return release
    raise RuntimeError("no focus-v* release found via the GitHub API")


def version_of(tag):
    return tag[len("focus-v"):] if tag.startswith("focus-v") else tag


def build_issue_title(expected):
    return f"[release-completeness] Windows build missing for {expected}"


def build_issue_body(result, run_url):
    lines = [
        f"Published release **{result['expected_version']}** has no Windows build in the update feed.",
        "",
        f"- Release: {result['release_url'] or '(unknown)'} (published {result['published_at'] or 'unknown'})",
        f"- Feed: {result['feed_url']} (shows versionName `{result['feed_version'] or '(none)'}`)",
        "- What is missing:",
    ]
    for item in result["missing"]:
        lines.append(f"  - {item}")
    lines += [
        "",
        "## How to fix",
        "",
        "Re-run the Windows release workflow for this tag "
        "(`Build and publish مُنظِّم Windows MSI`, workflow_dispatch with the tag "
        f"`focus-v{result['expected_version']}`), then check the feed again. "
        "The feed contract requires a Windows entry whose download URL ends in `.msi`.",
    ]
    if run_url:
        lines += ["", f"Failing check run: {run_url}"]
    lines += [
        "",
        "_Opened automatically by `.github/workflows/release-completeness.yml` "
        "(option A, 2-hour grace period). One open issue per version; duplicates are skipped._",
    ]
    return "\n".join(lines)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--grace-hours", type=float, default=2.0)
    parser.add_argument("--expected-version", default="")
    parser.add_argument("--dry-run", default="")
    parser.add_argument("--ignore-grace", default="")
    parser.add_argument("--run-url", default="")
    parser.add_argument("--feed-url", default=FEED_URL)
    parser.add_argument("--feed-file", default="")
    parser.add_argument("--release-json", default="")
    parser.add_argument("--out", default="completeness-result.json")
    parser.add_argument("--github-output", default="")
    args = parser.parse_args()

    dry_run = parse_bool(args.dry_run, default=False)
    ignore_grace = parse_bool(args.ignore_grace, default=False)
    token = os.environ.get("GITHUB_TOKEN") or None
    now = datetime.now(timezone.utc)

    result = {
        "status": "error",
        "expected_version": args.expected_version.strip() or None,
        "feed_version": None,
        "windows_present": False,
        "missing": [],
        "published_at": None,
        "grace_hours": args.grace_hours,
        "within_grace": False,
        "ignore_grace": ignore_grace,
        "release_url": None,
        "feed_url": args.feed_url if not args.feed_file else args.feed_file,
        "issue_title": None,
        "issue_body": None,
        "checked_at": now.isoformat(),
    }

    try:
        # --- expected release -------------------------------------------------
        if args.release_json:
            with open(args.release_json, "r", encoding="utf-8") as handle:
                release = json.load(handle)
        elif result["expected_version"]:
            releases = http_get_json(RELEASES_URL, token=token)
            release = next(
                (r for r in releases if version_of(r.get("tag_name", "")) == result["expected_version"]),
                None,
            )
            if release is None:
                # The expected version was never released: nothing to wait for.
                release = {"tag_name": f"focus-v{result['expected_version']}",
                           "published_at": None, "html_url": None}
        else:
            release = fetch_latest_release(token)
        result["expected_version"] = result["expected_version"] or version_of(release.get("tag_name", ""))
        result["published_at"] = release.get("published_at")
        result["release_url"] = release.get("html_url")

        # --- feed -------------------------------------------------------------
        if args.feed_file:
            with open(args.feed_file, "r", encoding="utf-8") as handle:
                feed = json.load(handle)
        else:
            feed = fetch_feed(args.feed_url)
        result["feed_version"] = feed.get("versionName")
        windows = feed.get("windows")

        # --- comparison --------------------------------------------------------
        missing = []
        if result["feed_version"] != result["expected_version"]:
            missing.append(
                f"feed versionName is `{result['feed_version']}`, expected `{result['expected_version']}`")
        if not isinstance(windows, dict):
            missing.append("feed has no `windows` object")
            result["windows_present"] = False
        else:
            result["windows_present"] = True
            url = windows.get("downloadUrl")
            if not isinstance(url, str) or not url:
                missing.append("`windows.downloadUrl` is empty")
            elif not url.endswith(".msi"):
                missing.append(f"`windows.downloadUrl` does not end in `.msi`: `{url}`")
            if windows.get("version") != result["expected_version"]:
                missing.append(
                    f"`windows.version` is `{windows.get('version')}`, "
                    f"expected `{result['expected_version']}`")
            size = windows.get("sizeBytes")
            if not isinstance(size, int) or size <= 0:
                missing.append(f"`windows.sizeBytes` is `{size}`, expected a positive number")
        result["missing"] = missing

        if not missing:
            result["status"] = "complete"
        else:
            published = parse_time(result["published_at"])
            if (
                not ignore_grace
                and published is not None
                and (now - published).total_seconds() < args.grace_hours * 3600
            ):
                result["status"] = "grace"
                result["within_grace"] = True
            else:
                result["status"] = "incomplete"
                result["issue_title"] = build_issue_title(result["expected_version"])
                result["issue_body"] = build_issue_body(result, args.run_url)
    except (urllib.error.URLError, urllib.error.HTTPError, http.client.HTTPException,
            ValueError, KeyError, OSError, RuntimeError) as error:
        result["status"] = "error"
        result["missing"] = [f"check failed: {error}"]
        print(f"ERROR: {error}", file=sys.stderr)

    with open(args.out, "w", encoding="utf-8") as handle:
        json.dump(result, handle, indent=2, ensure_ascii=False)

    if args.github_output:
        with open(args.github_output, "a", encoding="utf-8") as handle:
            handle.write(f"status={result['status']}\n")
            handle.write(f"expected_version={result['expected_version']}\n")
            handle.write(f"dry_run={'true' if dry_run else 'false'}\n")

    print(
        f"status={result['status']} expected={result['expected_version']} "
        f"feed={result['feed_version']} windows_present={result['windows_present']} "
        f"within_grace={result['within_grace']}"
    )
    for item in result["missing"]:
        print(f"  missing: {item}")
    if result["status"] == "incomplete":
        print(f"  would-open issue: {result['issue_title']} (dry_run={dry_run})")

    if result["status"] == "complete" or result["status"] == "grace":
        return 0
    if result["status"] == "incomplete":
        return 1
    return 2


if __name__ == "__main__":
    sys.exit(main())
