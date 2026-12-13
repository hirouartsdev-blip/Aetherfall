# Gera comandos de console: N assentamentos com M Personas cada, longe do spawn
# (chunks não carregados), mais alguns acontecimentos testemunhados.
import sys, random
n, m = int(sys.argv[1]), int(sys.argv[2])
r = random.Random(7)
out = []
factions = ['livingworld:mossfang_clan', 'livingworld:pillager_legion']
for i in range(n):
    x, z = r.randint(-20000, 20000), r.randint(-20000, 20000)
    f = factions[i % 2]
    for j in range(m):
        sp = 'livingworld:ogre' if j % 5 == 0 else 'livingworld:goblin'
        out.append(f'execute positioned {x + r.randint(-20, 20)} 80 {z + r.randint(-20, 20)} run lwe spawn {sp} {f}')
    out.append(f'execute positioned {x} 80 {z} run lwe settlement create "Assentamento {i}" {f}')
    if i % 3 == 0:
        deed = r.choice(['attacked_community', 'stole_from_community', 'helped_community', 'gave_gift'])
        out.append(f'execute positioned {x} 80 {z} run lwe debug witness {deed} 10')
print('\n'.join(out))
