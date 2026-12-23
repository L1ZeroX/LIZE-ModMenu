"""Prepare a separate build tree for the Japanese LIZE / Kerosene 0.9.1-alpha fork."""
from pathlib import Path
import shutil
import sys

def prepare(source: Path, out: Path):
    src = source / 'src'
    if out.exists() or source.resolve() in out.resolve().parents:
        raise SystemExit('Choose a new output directory outside the source.')
    if '"0.9.1-alpha"' not in (src/'version.h').read_text(encoding='utf-8-sig'):
        raise SystemExit('Expected 0.9.1-alpha. Use the standalone addon on current Kerosene.')
    main = (src/'main.cpp').read_text(encoding='utf-8-sig')
    anchor = 'ui::tick(now, dt);'
    if main.count(anchor)!=1 or 'lize::legacyTick' in main or main.count('#include "kerosene.h"')!=1:
        raise SystemExit('Unexpected main.cpp; left source unchanged.')
    for part in ['src','sdk']:
        shutil.copytree(source/part,out/part)
    a=Path(__file__).parent
    for f in ['channel.hpp','legacy.hpp']:
        shutil.copy2(a/f,out/'src'/f)
    main=main.replace('#include "kerosene.h"','#include "kerosene.h"\n#include "legacy.hpp"')
    (out/'src/main.cpp').write_text(main.replace(anchor,'lize::legacyTick();\n            '+anchor),encoding='utf-8')
    for file,code in [
        ('vehicles.cpp',(a/'legacy-vehicles.inc').read_text(encoding='utf-8')),
        ('player.cpp','namespace player { void lizeHeal(){ heal(); } }'),
        ('bookmarks.cpp','namespace bookmarks { bool lizeWaypoint(){ if(!HUD::IS_WAYPOINT_ACTIVE()) return false; waypoint(); return true; } }')]:
        with (out/'src'/file).open('a',encoding='utf-8') as f: f.write('\n'+code+'\n')

if __name__=='__main__':
    prepare(Path(sys.argv[1]),Path(sys.argv[2]))
