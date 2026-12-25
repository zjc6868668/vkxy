"""Check a VKXY production jar, including the architectures of nested Mach-O files."""
import hashlib
import io
import json
import os
import struct
import sys
import zipfile
from pathlib import Path

MAC = {0x01000007: "x86_64", 0x0100000C: "arm64"}


def architectures(data):
    magic = data[:4].hex()
    if magic in ("cffaedfe", "feedfacf"):
        order = "<" if magic == "cffaedfe" else ">"
        return {MAC.get(struct.unpack_from(order + "I", data, 4)[0], "unknown")}
    if magic in ("cafebabe", "cafebabf", "bebafeca", "bfbafeca"):
        order = ">" if magic.startswith("ca") else "<"
        step = 20 if magic in ("cafebabe", "bebafeca") else 32
        count = struct.unpack_from(order + "I", data, 4)[0]
        return {MAC.get(struct.unpack_from(order + "I", data, 8 + step*i)[0], "unknown")
                for i in range(count)}
    raise ValueError("Unexpected Mach-O header " + magic)


def verify(path, sha):
    if not sha or len(sha) != 40:
        raise ValueError("Missing commit SHA")
    resources = Path("src/main/resources")
    with zipfile.ZipFile(path) as jar:
        assert jar.testzip() is None
        names = set(jar.namelist())
        assert len(names) == len(jar.namelist()), "duplicate entries"
        meta = json.loads(jar.read("fabric.mod.json"))
        assert meta["custom"]["commit"] == sha
        assert meta["id"] == "voxy"
        assert meta["depends"] == {"minecraft": "=26.4", "fabricloader": ">=0.20.1",
                                   "java": ">=25", "fabric-api": ">=0.169.3", "sodium": "=0.9.4"}
        assert meta["breaks"]["iris"] == ["<1.12.5", ">1.12.5"]
        assert meta["accessWidener"] == "voxy.accesswidener"
        assert jar.read(meta["accessWidener"]) == (resources/meta["accessWidener"]).read_bytes()
        configs = {m if isinstance(m, str) else m["config"] for m in meta["mixins"]}
        assert configs == {"client.voxy.mixins.json", "common.voxy.mixins.json"}
        for cfg in configs:
            info = json.loads(jar.read(cfg))
            assert info["required"] and info["injectors"]["defaultRequire"] == 1
            for mixin in info.get("mixins", []) + info.get("client", []):
                target = (info["package"] + "." + mixin).replace(".", "/") + ".class"
                assert target in names, target
        classes = [n for n in names if n.startswith("me/cortex/voxy/") and n.endswith(".class")]
        assert "me/cortex/voxy/client/core/vulkan/pipeline/VulkanRenderSystem.class" in classes
        assert not any(n.startswith("vkxy/ci/") or n.endswith("VulkanShaderCompileTest.class") for n in names)
        for n in classes:
            assert jar.read(n)[:8] == bytes.fromhex("cafebabe00000045"), n
        shaders = [p for p in (resources/"assets/voxy/shaders").rglob("*") if p.is_file()]
        assert shaders
        for p in shaders:
            assert jar.read(str(p.relative_to(resources))) == p.read_bytes(), p
        nested = {entry["file"] for entry in meta["jars"]}
        assert nested == {n for n in names if n.endswith(".jar")}
        natives = {k: set() for k in ("rocksdb", "lmdb", "zstd")}
        found = set()
        for n in sorted(nested):
            assert not any(s in n.lower() for s in ("-dev.", "-sources.", "dummyprovider", "javadoc",
                                                   "sodium-", "iris-", "lithium-", "modmenu-")), n
            with zipfile.ZipFile(io.BytesIO(jar.read(n))) as lib:
                assert lib.testzip() is None, n
                for entry in lib.namelist():
                    if entry in ("org/rocksdb/RocksDB.class", "org/lwjgl/util/lmdb/LMDB.class",
                                 "org/lwjgl/util/zstd/Zstd.class"):
                        found.add(entry)
                    if entry.endswith((".dylib", ".jnilib")):
                        for key, archs in natives.items():
                            if key in n.lower():
                                archs.update(architectures(lib.read(entry)))
        assert len(found) == 3, found
        for key, archs in natives.items():
            assert set(MAC.values()) <= archs, (key, archs)
        print("Verified", sha, len(classes), "classes,", len(shaders), "shaders,", natives)
    print(hashlib.sha256(path.read_bytes()).hexdigest(), path.name)


if __name__ == "__main__":
    if not __debug__:
        sys.exit("Run without -O to retain validation checks")
    verify(Path(sys.argv[1]), os.environ["GITHUB_SHA"])
