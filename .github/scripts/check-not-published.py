#!/usr/bin/env python3
"""Refuse a release whose coordinates already exist on maven.398ja.xyz/releases (imani-deploy#831).

Walks the Maven reactor from ./pom.xml (the <modules> lists, recursively). For every module that
deploys (maven.deploy.skip is not true, packaging is not skipped), it sends an anonymous HEAD for
<repo>/<group path>/<artifactId>/<version>/<artifactId>-<version>.pom.

Fails closed: any answer other than 404 (200, 401, 5xx, timeout, DNS) refuses the release.
It never sends credentials and never writes.

usage: check-not-published.py [--version X.Y.Z]
  Default: each module's own version (inherited from its parent if unset).
  --version overrides it for every module (dry runs).
  On a tag build (GITHUB_REF_TYPE=tag) the root pom version must equal the tag.
"""
import os, sys, urllib.request, urllib.error, xml.etree.ElementTree as ET

NS = "{http://maven.apache.org/POM/4.0.0}"
REPO = os.environ.get("RELEASES_URL", "https://maven.398ja.xyz/releases").rstrip("/")


def txt(el, path):
    x = el.find(path)
    return x.text.strip() if x is not None and x.text else None


def modules(dirpath, parent_group=None, parent_version=None):
    root = ET.parse(os.path.join(dirpath, "pom.xml")).getroot()
    group = txt(root, NS + "groupId") or txt(root, f"{NS}parent/{NS}groupId") or parent_group
    version = txt(root, NS + "version") or txt(root, f"{NS}parent/{NS}version") or parent_version
    art = txt(root, NS + "artifactId")
    skip = (txt(root, f"{NS}properties/{NS}maven.deploy.skip") or "").lower() == "true"
    for plugin in root.iter(NS + "plugin"):
        if txt(plugin, NS + "artifactId") == "maven-deploy-plugin":
            if (txt(plugin, f"{NS}configuration/{NS}skip") or "").lower() == "true":
                skip = True
    yield group, art, version, skip
    for m in root.iter(NS + "module"):
        sub = os.path.join(dirpath, m.text.strip())
        if os.path.isfile(os.path.join(sub, "pom.xml")):
            yield from modules(sub, group, version)


def head(url):
    req = urllib.request.Request(url, method="HEAD", headers={"User-Agent": "release-guard/1"})
    try:
        with urllib.request.urlopen(req, timeout=20) as r:
            return r.status
    except urllib.error.HTTPError as e:
        return e.code
    except Exception as e:  # network failure: fail closed
        return f"error: {e.__class__.__name__}"


def main():
    args = sys.argv[1:]
    root = ET.parse("pom.xml").getroot()
    pom_version = txt(root, NS + "version")
    if "--version" in args and len(args) > args.index("--version") + 1:
        override = args[args.index("--version") + 1]
    elif "--version" in args:
        print("::error::--version needs a value")
        return 1
    else:
        override = None
    if os.environ.get("GITHUB_REF_TYPE") == "tag":
        tag = os.environ.get("GITHUB_REF_NAME", "")
        if tag.rsplit("v", 1)[-1] != pom_version:
            print(f"::error::tag {tag} does not match the root pom version {pom_version}")
            return 1
    bad = 0
    seen = set()
    for group, art, mod_version, skip in modules("."):
        if skip or (group, art) in seen:
            continue
        seen.add((group, art))
        version = override or mod_version
        if not version or version.endswith("-SNAPSHOT") or "${" in version:
            bad += 1
            print(f"::error::{group}:{art}: refusing to release version '{version}' to releases")
            continue
        url = f"{REPO}/{group.replace('.', '/')}/{art}/{version}/{art}-{version}.pom"
        code = head(url)
        if code == 404:
            print(f"ok   {group}:{art}:{version} not published")
        else:
            bad += 1
            print(f"::error::{group}:{art}:{version} -> {code}. Already published or registry unreachable. Bump the version; never redeploy.")
    if not seen:
        print("::error::no deployable modules found")
        return 1
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
