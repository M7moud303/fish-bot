"""Check every com.fishbot import against where the symbol is actually declared.

Run from the repository root:  python3 tools/check-imports.py .

What it catches: an import of a symbol from the wrong package - `import com.fishbot.capture.EventRecorder` when
EventRecorder lives in com.fishbot.record - and an import of a package that does not exist. A member of a class or its
companion written out in full (com.fishbot.capture.CaptureService.Companion.DEAD_MAN_SILENCE_MS) is resolved against
the package of the class rather than reported.

What it cannot do: it is a text scan, not a compiler. It says nothing about types, about whether a call has the right
number or kind of arguments, about overload resolution, or about code that is correct only under a Kotlin rule this
script has never heard of. A clean run is not a build. It exists because two wrong-package imports reached a delivered
patch in one night, and because nothing in this project compiles on the machine the patches are cut on.
"""

import io,re,glob,sys
root=sys.argv[1] if len(sys.argv)>1 else "."
decl={}; pkgs=set(); files=glob.glob(root+"/app/src/**/*.kt", recursive=True)
src={p:io.open(p,encoding="utf-8").read() for p in files}
for p,s in src.items():
    m=re.search(r"^package ([\w.]+)",s,re.M)
    if not m: continue
    pkg=m.group(1); pkgs.add(pkg)
    for d in re.finditer(r"^(?:@\w+\s*)?(?:public |internal |private |abstract |sealed |data |enum |open |annotation |inline )*(?:class|object|interface|typealias) (\w+)",s,re.M):
        decl[(pkg,d.group(1))]=p
bad=[]
for p,s in src.items():
    for m in re.finditer(r"^import (com\.fishbot\.[\w.]+)\.(\w+)\s*$",s,re.M):
        path,name=m.group(1),m.group(2)
        parent,_,leaf=path.rpartition(".")
        if (parent,leaf) in decl or (path,name) in decl: continue
        # A member of a class or its companion, written out in full: pkg.Class.Symbol or
        # pkg.Class.Companion.Symbol. The leaf package is the package of the class, so the symbol is looked for
        # there rather than reported as a bad import.
        parts=path.split(".")
        if path not in pkgs and len(parts)>1:
            for cut in range(len(parts)-1,0,-1):
                cand=".".join(parts[:cut])
                if cand in pkgs:
                    hit=False
                    for q,t in src.items():
                        pm=re.search(r"^package ([\w.]+)",t,re.M)
                        if not pm or pm.group(1)!=cand: continue
                        if re.search(r"\b(?:fun |val |var |const val )%s\b"%name,t): hit=True; break
                    if not hit: bad.append((p,path,name))
                    break
            else:
                bad.append((p,path,name))
        elif path in pkgs:
            ok=False
            for q,t in src.items():
                pm=re.search(r"^package ([\w.]+)",t,re.M)
                if not pm or pm.group(1)!=path: continue
                if re.search(r"\b(?:fun |val |var |const val )(?:[\w.<>]+\.)?%s\b"%name,t): ok=True; break
            if not ok: bad.append((p,path,name))
        else:
            bad.append((p,path,name))
for b in bad: print("BAD-IMPORT",b[0],"|",b[2],"not in",b[1])
print("bad imports:",len(bad))
