#!/usr/bin/env python3
"""Baixa plugins/dependências (via curl, que atravessa o proxy) para um
repositório Maven local, para o Gradle compilar offline.
O Java/Gradle não consegue usar o proxy deste ambiente (conexão resetada),
mas o curl consegue."""
import json, os, re, subprocess, sys
import xml.etree.ElementTree as ET

ROOT = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.join(ROOT, "local-maven")
REPOS = [
    "https://dl.google.com/dl/android/maven2",
    "https://repo.maven.apache.org/maven2",
    "https://plugins.gradle.org/m2",
]
NS = {"m": "http://maven.apache.org/POM/4.0.0"}

def path_of(g, a, v, filename):
    return os.path.join(REPO, g.replace(".", "/"), a, v, filename)

def url_of(base, g, a, v, filename):
    return f"{base}/{g.replace('.', '/')}/{a}/{v}/{filename}"

def fetch(g, a, v, filename):
    dest = path_of(g, a, v, filename)
    if os.path.exists(dest) and os.path.getsize(dest) > 0:
        return dest
    os.makedirs(os.path.dirname(dest), exist_ok=True)
    repos = REPOS
    if g.startswith(("androidx.", "com.google.", "com.android")):
        repos = [REPOS[0], REPOS[1], REPOS[2]]
    elif "gradle.plugin" in a:
        repos = [REPOS[2], REPOS[1], REPOS[0]]
    else:
        repos = [REPOS[1], REPOS[0], REPOS[2]]
    for base in repos:
        r = subprocess.run(
            ["curl", "-sfL", "--max-time", "60", "-o", dest + ".tmp",
             url_of(base, g, a, v, filename)],
            capture_output=True)
        if r.returncode == 0 and os.path.getsize(dest + ".tmp") > 0:
            os.rename(dest + ".tmp", dest)
            return dest
    if os.path.exists(dest + ".tmp"):
        os.remove(dest + ".tmp")
    return None

seen = set()
queue = []

def enqueue(g, a, v):
    if not v or v.startswith("[") or v.startswith("("):
        # faixa de versão: pega o limite inferior
        m = re.search(r"[\d][\dA-Za-z.\-]*", v or "")
        if not m:
            return
        v = m.group(0)
    v = v.strip()
    key = (g, a, v)
    if key not in seen:
        seen.add(key)
        queue.append(key)

def resolve_props(text, props):
    for _ in range(5):
        m = re.search(r"\$\{([^}]+)\}", text or "")
        if not m:
            break
        text = text.replace(m.group(0), props.get(m.group(1), ""))
    return text

def process(g, a, v):
    # .module (Gradle metadata) tem as dependências mais fiéis
    module = fetch(g, a, v, f"{a}-{v}.module")
    pom = fetch(g, a, v, f"{a}-{v}.pom")
    if module:
        try:
            data = json.load(open(module))
            for variant in data.get("variants", []):
                if variant.get("name", "").endswith(("Sources", "Javadoc")):
                    continue
                for dep in variant.get("dependencies", []):
                    ver = dep.get("version", {})
                    dv = ver.get("requires") or ver.get("prefers") or ver.get("strictly")
                    enqueue(dep["group"], dep["module"], dv)
                for dep in variant.get("dependencyConstraints", []):
                    ver = dep.get("version", {})
                    dv = ver.get("requires") or ver.get("prefers")
                    enqueue(dep["group"], dep["module"], dv)
        except Exception as e:
            print(f"  ! module parse {g}:{a}:{v}: {e}", file=sys.stderr)
    if pom:
        try:
            root = ET.parse(pom).getroot()
            props = {}
            pel = root.find("m:properties", NS)
            if pel is not None:
                for child in pel:
                    props[child.tag.split("}")[-1]] = child.text or ""
            props["project.version"] = v
            props["pom.version"] = v
            # parent pom
            parent = root.find("m:parent", NS)
            if parent is not None:
                pg = parent.findtext("m:groupId", namespaces=NS)
                pa = parent.findtext("m:artifactId", namespaces=NS)
                pv = parent.findtext("m:version", namespaces=NS)
                if pg and pa and pv:
                    enqueue(pg, pa, resolve_props(pv, props))
            # dependencyManagement (BOMs importados)
            for dep in root.findall(".//m:dependencyManagement//m:dependency", NS):
                dg = dep.findtext("m:groupId", namespaces=NS)
                da = dep.findtext("m:artifactId", namespaces=NS)
                dv = dep.findtext("m:version", namespaces=NS)
                if dg and da and dv:
                    enqueue(resolve_props(dg, props), resolve_props(da, props),
                            resolve_props(dv, props))
            deps_el = root.find("m:dependencies", NS)
            if deps_el is not None:
                for dep in deps_el.findall("m:dependency", NS):
                    scope = dep.findtext("m:scope", default="compile", namespaces=NS)
                    if scope in ("test", "provided", "system"):
                        continue
                    if dep.findtext("m:optional", default="false", namespaces=NS) == "true":
                        continue
                    dg = dep.findtext("m:groupId", namespaces=NS)
                    da = dep.findtext("m:artifactId", namespaces=NS)
                    dv = dep.findtext("m:version", namespaces=NS)
                    if dg and da and dv:
                        enqueue(resolve_props(dg, props), resolve_props(da, props),
                                resolve_props(dv, props))
            packaging = root.findtext("m:packaging", default="jar", namespaces=NS)
        except Exception as e:
            print(f"  ! pom parse {g}:{a}:{v}: {e}", file=sys.stderr)
            packaging = "jar"
    else:
        packaging = "jar"
        print(f"  ! sem POM: {g}:{a}:{v}", file=sys.stderr)
    # artefato principal
    if packaging in ("jar", "aar", "bundle"):
        ext = "aar" if packaging == "aar" else "jar"
        if not fetch(g, a, v, f"{a}-{v}.{ext}"):
            # tenta a outra extensão
            fetch(g, a, v, f"{a}-{v}.{'jar' if ext == 'aar' else 'aar'}")

SEEDS = [
    ("org.jetbrains.kotlin", "kotlin-stdlib", "2.0.21"),
    ("org.jetbrains.kotlin", "kotlin-reflect", "2.0.21"),
    # plugins (versões alinhadas ao repo local da toolchain quando possível)
    ("com.android.application", "com.android.application.gradle.plugin", "8.13.2"),
    ("org.jetbrains.kotlin.android", "org.jetbrains.kotlin.android.gradle.plugin", "2.1.0"),
    ("org.jetbrains.kotlin.plugin.compose", "org.jetbrains.kotlin.plugin.compose.gradle.plugin", "2.1.0"),
    # dependências do app
    ("im.molly", "monero-wallet-sdk", "1.0.0"),
    ("org.jetbrains.kotlinx", "kotlinx-coroutines-android", "1.9.0"),
    ("androidx.core", "core-ktx", "1.15.0"),
    ("androidx.biometric", "biometric", "1.1.0"),
    ("androidx.fragment", "fragment-ktx", "1.8.5"),
    ("com.google.zxing", "core", "3.5.3"),
    ("com.google.android.gms", "play-services-auth", "21.3.0"),
]

if __name__ == "__main__":
    for g, a, v in SEEDS:
        enqueue(g, a, v)
    from concurrent.futures import ThreadPoolExecutor
    done = 0
    while queue:
        batch, queue[:] = queue[:], []
        with ThreadPoolExecutor(max_workers=8) as ex:
            list(ex.map(lambda t: process(*t), batch))
        done += len(batch)
        print(f"[{done}/{len(seen)}] lote ok", flush=True)
    print(f"OK: {len(seen)} artefatos em {REPO}")
