import pathlib
import re

controllers_dir = pathlib.Path("backend/src/main/java/com/apartmentledger")
files = sorted(controllers_dir.rglob("*Controller.java"))

mapping_re = re.compile(r"@(Get|Post|Put|Delete|Patch|Request)Mapping\b(?:\(([^)]*)\))?")
preauth_re = re.compile(r'@PreAuthorize\("([^"]+)"\)')
method_re = re.compile(r"public\s+[\w<>\[\],\s]+\s+(\w+)\s*\(")

print(f"{'Controller':<30} | {'Method':<24} | {'HTTP/Path':<45} | {'Guard (@PreAuthorize)'}")
print("-" * 135)

for f in files:
    text = f.read_text(encoding="utf-8")
    lines = text.splitlines()
    class_guard = "(none)"
    class_path = ""
    pending_annotations = []
    in_class = False
    for line in lines:
        s = line.strip()
        if not in_class:
            if s.startswith("@PreAuthorize"):
                m = preauth_re.search(s)
                if m:
                    class_guard = m.group(1)
            elif s.startswith("@RequestMapping"):
                m = re.search(r'"([^"]+)"', s)
                if m:
                    class_path = m.group(1)
            elif re.match(r"public\s+class\s+\w+", s):
                in_class = True
            continue

        if s.startswith("@"):
            pending_annotations.append(s)
        elif method_re.match(s):
            m_name = method_re.match(s).group(1)
            ann_str = " ".join(pending_annotations)
            m_guard = preauth_re.search(ann_str)
            guard = m_guard.group(1) if m_guard else f"(class) {class_guard}"
            m_map = mapping_re.search(ann_str)
            if m_map:
                verb = m_map.group(1).upper()
                sub = ""
                if m_map.group(2):
                    pm = re.search(r'"([^"]+)"', m_map.group(2))
                    if pm:
                        sub = pm.group(1)
                route = f"{verb} {class_path}{sub}"
                print(f"{f.name:<30} | {m_name:<24} | {route:<45} | {guard}")
            pending_annotations = []
        elif s and not s.startswith("//") and not s.startswith("/*") and not s.startswith("*"):
            if not any(s.startswith(k) for k in ("private ", "public ", "}", "return ", "if ")):
                pass
            else:
                pending_annotations = []
