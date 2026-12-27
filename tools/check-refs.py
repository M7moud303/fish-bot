"""Check that every com.fishbot type a file names is one its package imports.

Run from the repository root:  python3 tools/check-refs.py .

What it catches: a simple name used in a file whose package neither declares it nor imports it - the case where a patch
replaces `com.fishbot.record.EventRecorder` with `EventRecorder` and forgets the import. Wildcard imports are honoured,
names written out in full in the code are skipped, and names that are not com.fishbot types (android, kotlin, junit) are
left alone.

What it cannot do: it is a text scan, not a compiler. It does not resolve types, does not check arity, does not know
about generics, overloads or extension functions, and a KDoc link to a type from another package shows up as a hit
unless the name is imported. A clean run is not a build.

One shape still shows up on a clean tree: a type name inside a message string that is built across several lines.
Read a hit before believing it.
"""

import io,re,glob,sys
root=sys.argv[1] if len(sys.argv)>1 else "."
files=glob.glob(root+"/app/src/**/*.kt",recursive=True)
src={p:io.open(p,encoding="utf-8").read() for p in files}
decl={}; pkgof={}
for p,s in src.items():
    m=re.search(r"^package ([\w.]+)",s,re.M)
    if not m: continue
    pkg=m.group(1); pkgof[p]=pkg
    for d in re.finditer(r"^(?:@\w+\s*)?(?:public |internal |private |abstract |sealed |data |enum |open |annotation |inline )*(?:class|object|interface|typealias) (\w+)",s,re.M):
        decl.setdefault(d.group(1),set()).add(pkg)
allpkgs=set(pkgof.values())
problems=[]
for p,s in src.items():
    pkg=pkgof.get(p)
    if not pkg: continue
    imports=re.findall(r"^import ([\w.*]+)",s,re.M)
    imported_pkgs=set()
    imported_syms=set()
    for i in imports:
        if i.endswith(".*"):
            imported_pkgs.add(i[:-2])
        else:
            imported_syms.add(i.rsplit(".",1)[-1])
            if i in allpkgs: imported_pkgs.add(i)
    own=set(re.findall(r"^\s*(?:private |internal |public )?(?:class|object|interface|typealias) (\w+)",s,re.M))
    body=re.sub(r"^import .*$","",s,flags=re.M)
    # KDoc links and qualified access are not uses that need an import: a link is documentation, and `Owner.Name`
    # names a member of a type that is itself checked. What matters is a bare name, which is the shape that fails.
    body=re.sub(r"/\*[\s\S]*?\*/","",body)
    # A type name inside a string is a path or a message, not a reference.
    body=re.sub(r'"""[\s\S]*?"""','""',body)
    body=re.sub(r'"(\\.|[^"\\])*"','""',body)
    # And a name in a line comment is prose, not a reference.
    body=re.sub(r"//[^\n]*","",body)
    for u in set(re.findall(r"(?<!\w)(?<!\.)([A-Z]\w*)\b",body)):
        if u in imported_syms or u in own: continue
        pk=decl.get(u)
        if not pk: continue
        if pkg in pk or pk & imported_pkgs: continue
        if any(f"{q}.{u}" in body for q in pk): continue   # written out in full in the code
        problems.append((p,pkg,u,sorted(pk)))
for p,pkg,u,pk in problems:
    print("UNRESOLVED",p.replace(root+"/app/src/",""),"|",u,"declared in",pk,"| file package",pkg)
print("problems:",len(problems))
