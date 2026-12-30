#!/usr/bin/env python3
"""Builds every mod in this folder from source into out/dist, and the index the launchers read.

Needs a JDK 24 or newer and Python 3. The same sources and JDK give the same bytes: sorted entries, fixed dates, stored
without compression. The index pins the gethooked.jar it was built with by SHA-256, as the release of ../VERSION: what is
published has to be built with the jar of that release. Without --gethooked it is the one ../loader/build.sh made.
"""
import argparse, hashlib, io, json, os, pathlib, re, shutil, subprocess, sys, urllib.request, zipfile

ROOT = pathlib.Path(__file__).resolve().parent
OUT = ROOT / "out"
RELEASES = "https://github.com/SKonstruct/gethooked/releases/download/"
RELEASE = RELEASES + "mods/"


def fail(why):
    sys.exit(f"build.py: {why}")


def sha256(data):
    return hashlib.sha256(data).hexdigest()


def runtime(jar):
    if not jar.is_file():
        fail(f"{jar} is not there: run ../loader/build.sh, or name one with --gethooked")
    data, version = jar.read_bytes(), (ROOT.parent / "VERSION").read_text().strip()
    with zipfile.ZipFile(io.BytesIO(data)) as z:
        inside = z.read("com/sirdank/gethooked/version").decode().strip()
    if inside != version:
        fail(f"{jar} is gethooked {inside}, VERSION says {version}")
    return {"version": version, "url": f"{RELEASES}v{version}/gethooked.jar", "sha256": sha256(data), "size": len(data), "minJava": 24}


def library(folder, classes):
    """Unpacks the jars a mod's libs.json pins into its classes; they ship inside the mod's zip."""
    classes.mkdir(parents=True, exist_ok=True)
    listed = folder / "libs.json"
    for lib in json.loads(listed.read_text()) if listed.is_file() else []:
        with urllib.request.urlopen(lib["url"]) as r:
            data = r.read()
        if sha256(data) != lib["sha256"]:
            fail(f"{folder.name}: {lib['url']} is not the pinned file")
        with zipfile.ZipFile(io.BytesIO(data)) as z:
            z.extractall(classes, [n for n in z.namelist() if n.endswith(".class") and not n.startswith("META-INF/")])


def build(folder, jar):
    info = json.loads((folder / "mod.json").read_text())["mod"]
    if info["id"] != folder.name:
        fail(f"{folder.name}: the id must be the folder's name")
    if not re.fullmatch(r"\d+\.\d+\.\d+", info["version"]):
        fail(f"{folder.name}: the version must look like 1.2.3")
    classes = OUT / "classes" / folder.name
    sources = sorted(str(p) for p in (folder / "src").rglob("*.java"))
    # the launcher lists them, so the list has to be the truth
    listed = {c["command"].split()[0] for c in info.get("commands", [])}
    there = {"/" + name for p in sources for name in re.findall(r'\.command\("([^"]+)"', pathlib.Path(p).read_text())}
    if listed != there or any(not c.get("does") for c in info.get("commands", [])):
        fail(f"{folder.name}: \"commands\" in mod.json lists {sorted(listed)}, the code has {sorted(there)}; each needs a \"does\"")
    library(folder, classes)
    subprocess.run(["javac", "--release", "24", "-Xlint:all", "-Werror", "-encoding", "UTF-8", "-cp", os.pathsep.join([str(jar), str(classes)]), "-d", str(classes), *sources], check=True)
    files = {p.relative_to(classes).as_posix(): p.read_bytes() for p in classes.rglob("*") if p.is_file()}
    files |= {p.relative_to(folder).as_posix(): p.read_bytes() for p in (folder / "res").rglob("*") if p.is_file()}
    files["mod.json"] = (folder / "mod.json").read_bytes()
    name = f"{info['id']}-{info['version']}.zip"
    with zipfile.ZipFile(OUT / "dist" / name, "w", zipfile.ZIP_STORED) as z:
        for path in sorted(files):
            entry = zipfile.ZipInfo(path, (1980, 1, 1, 0, 0, 0))
            entry.create_system = 3
            z.writestr(entry, files[path])
    data = (OUT / "dist" / name).read_bytes()
    keep = {k: info[k] for k in ("id", "name", "version", "author", "description", "api")}
    return keep | {"uses": sorted(info.get("uses", [])), "url": RELEASE + name, "sha256": sha256(data), "size": len(data)}


def check(jar, mods):
    """gethooked reads the zips the way it does in the game; a mod it refuses (a use it did not list, say) fails the build."""
    folder = OUT / "check"
    shutil.copytree(OUT / "dist", folder)
    run = subprocess.run(["java", f"-javaagent:{jar}={folder}", str(ROOT / "tools" / "Nothing.java")], check=True, capture_output=True, text=True)
    bad = [line for line in run.stdout.splitlines() if re.match(r"\[gethooked\] (mod .* is off|off:)", line)]
    if bad or "[gethooked] ready" not in run.stdout:
        fail("\n".join(bad) or f"gethooked did not start:\n{run.stdout}{run.stderr}")
    print(f"gethooked accepts {len(mods)} mods")


def new(mod, name):
    """A folder in here that builds and does one small thing, out of the template."""
    folder, package = ROOT / mod, re.sub(r"[-_]", "", mod)
    if not re.fullmatch(r"[a-z][a-z0-9_-]{1,63}", mod):
        fail("the id must be 2 to 64 of a-z, 0-9, - and _")
    if folder.exists() or mod == "out":
        fail(f"{mod} exists")
    entry = "".join(w.capitalize() for w in re.split(r"[-_]", mod))
    # some words are taken by Java or the template
    package, entry = package + "mod" if package in ("new", "int", "do", "if", "for", "switch", "case", "class", "package", "mod") else package, entry + "Mod" if entry == "Mod" else entry
    said = lambda s: json.dumps(s, ensure_ascii=False)[1:-1]
    text = (ROOT.parent / "template/src/main/resources/mod.json").read_text()
    text = text.replace("mymod.MyMod", f"{package}.{entry}").replace("/mymod", f"/{package[:32]}").replace("my-mod", mod).replace("My mod", said(name)).replace("${version}", "1.0.0")
    code = (ROOT.parent / "template/src/main/java/mymod/MyMod.java").read_text().replace('"mymod"', f'"{package[:32]}"').replace("package mymod", f"package {package}").replace("MyMod", entry)
    source = folder / "src" / package / f"{entry}.java"
    source.parent.mkdir(parents=True)
    source.write_text(code)
    (folder / "mod.json").write_text(text)
    print(f"mods/{mod} is there. Build it with mods/build.py")


def main():
    args = argparse.ArgumentParser(description=__doc__)
    args.add_argument("--gethooked", type=pathlib.Path, default=ROOT.parent / "loader/out/gethooked.jar", help="the gethooked.jar to build with")
    args.add_argument("--new", nargs=2, metavar=("ID", "NAME"), help="start a mod and stop")
    args = args.parse_args()
    if args.new:
        return new(*args.new)
    jar = args.gethooked.resolve()
    pin = runtime(jar)
    shutil.rmtree(OUT, ignore_errors=True)
    (OUT / "dist").mkdir(parents=True)
    mods = [build(f, jar) for f in sorted(ROOT.iterdir()) if (f / "mod.json").is_file()]
    check(jar, mods)
    pack = json.loads((ROOT / "pack.json").read_text())["mods"]
    unknown = set(pack) - {m["id"] for m in mods}
    if unknown:
        fail(f"pack.json names mods that are not here: {sorted(unknown)}")
    index = {"schema": 1, "runtime": pin, "mods": mods, "pack": pack}
    (OUT / "dist" / "index.json").write_text(json.dumps(index, indent=2) + "\n")
    print((OUT / "dist" / "index.json").read_text(), end="")


if __name__ == "__main__":
    main()
