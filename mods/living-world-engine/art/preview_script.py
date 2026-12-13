"""Gera o roteiro de prévia: cada criatura em cada pose, de frente, de lado e de costas."""
import sys

out = sys.argv[1]
creatures = sys.argv[2].split(",")
poses = sys.argv[3].split(",") if len(sys.argv) > 3 else ["leisure", "work", "eat", "sleep"]
dist = {"goblin": 3.4, "ogre": 7.2, "kingsandmonsters:ogre_grunt": 7.2}
eye = {"goblin": 0.75, "ogre": 1.55, "kingsandmonsters:ogre_grunt": 1.55}
lines = ["hud off", "cmd gamerule doDaylightCycle false", "cmd gamerule doWeatherCycle false",
         "cmd gamerule doMobSpawning false", "cmd time set 6000", "cmd weather clear", "wait 20"]
for c in creatures:
    lines.append(f"cmd tp @s 0.5 {-60 + eye[c] - 1.62:.2f} {0.5 + dist[c]:.2f} 180 0")
    for pose in poses:
        for yaw, view in ((0, "frente"), (90, "lado"), (180, "costas"), (35, "tres-quartos")):
            if pose != "leisure" and view in ("costas",):
                continue
            ent = c if ":" in c else "livingworld:" + c
            # some com o corpo anterior pelo vazio (sem a nuvem de partículas do /kill)
            lines += ["cmd tp @e[type=!player] 0.5 -400 0.5",
                      f"cmd summon {ent} 0.5 -60 0.5 {{NoAI:1b,Rotation:[{yaw}f,0f],LwePose:\"{pose}\"}}",
                      "wait 25", f"shot {c.split(chr(58))[-1]}-{pose}-{view}"]
lines.append("quit")
open(out, "w").write("\n".join(lines) + "\n")
