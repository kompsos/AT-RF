# python tools/check_models.py: finds models the game can't load, and faces of two boxes in one plane that differ in colour where nobody covers them: those flicker in the game
import json,math,sys
from pathlib import Path
from PIL import Image
AX={'x':0,'y':1,'z':2}
D={'east':(0,1),'west':(0,0),'up':(1,1),'down':(1,0),'south':(2,1),'north':(2,0)}
def rot(p,r,s=1):
    if not r or not r.get('angle'): return p
    a=math.radians(r['angle'])*s;c,n=math.cos(a),math.sin(a);o=r['origin'];q=[p[i]-o[i] for i in range(3)];k=AX[r['axis']]
    x,y,z=q
    q={0:[x,y*c-z*n,y*n+z*c],1:[x*c+z*n,y,-x*n+z*c],2:[x*c-y*n,x*n+y*c,z]}[k]
    return [q[i]+o[i] for i in range(3)]
def inside(p,e):
    q=rot(p,e.get('rotation'),-1); return all(e['from'][i]-1e-6<q[i]<e['to'][i]+1e-6 for i in range(3))
def colour(e,d,p,im):
    f,t=e['from'],e['to'];g=lambda i:(p[i]-f[i])/((t[i]-f[i]) or 1)
    s,v={'north':(1-g(0),1-g(1)),'south':(g(0),1-g(1)),'west':(g(2),1-g(1)),'east':(1-g(2),1-g(1)),'up':(g(0),g(2)),'down':(g(0),1-g(2))}[d]
    F=e['faces'][d];
    if F.get('rotation'):
        for _ in range(F['rotation']//90): s,v=v,1-s
    u=F.get('uv',[0,0,16,16]);T=im.get(F['texture'][1:])
    if T is None: return None
    c=T.getpixel((min(T.width-1,max(0,int((u[0]+(u[2]-u[0])*s)/16*T.width))),min(T.height-1,max(0,int((u[1]+(u[3]-u[1])*v)/16*T.height)))))
    return c if c[3]>20 else None
n=0
for base in sys.argv[1:] or ('src/main/resources/assets/atrf',):
    for p in sorted(Path(base,'models').rglob('*.json')):
        m=json.loads(p.read_text('utf-8'));E=m.get('elements') or []
        if not E: continue
        if any(not -16<=v<=32 for e in E for v in e['from']+e['to']): n+=1;print(p.stem,'is larger than the game allows')
        im={}
        for k,v in m.get('textures',{}).items():
            if ':' in v:
                f=Path(base,'textures',v.split(':')[1]+'.png')
                if f.exists(): im[k]=Image.open(f).convert('RGBA')
        out=[]
        for d,(k,s) in D.items():
            side='to' if s else 'from'
            F=[(i,e) for i,e in enumerate(E) if d in e['faces']];u,v=[a for a in range(3) if a!=k]
            for x in range(len(F)):
                for y in range(x):
                    (i,a),(j,b)=F[x],F[y]
                    if a.get('rotation')!=b.get('rotation') or abs(a[side][k]-b[side][k])>1e-4: continue
                    lo=[max(a['from'][q],b['from'][q]) for q in (u,v)];hi=[min(a['to'][q],b['to'][q]) for q in (u,v)]
                    if min(hi[0]-lo[0],hi[1]-lo[1])<0.02: continue
                    bad=0
                    for g in range(6):
                        for h in range(6):
                            q=[0,0,0];q[u]=lo[0]+(hi[0]-lo[0])*(g+.5)/6;q[v]=lo[1]+(hi[1]-lo[1])*(h+.5)/6;q[k]=a[side][k]
                            ca,cb=colour(a,d,q,im),colour(b,d,q,im)
                            if ca is None or cb is None or sum(abs(ca[c]-cb[c]) for c in range(3))<18: continue
                            q[k]+=0.02 if s else -0.02;w=rot(q,a.get('rotation'))
                            if not any(inside(w,e) for e in E): bad+=1
                    if bad: out.append((d,j,i,[round(hi[q]-lo[q],2) for q in (0,1)],bad,[round(c,2) for c in a['from']]))
        if out: n+=1;print(p.parent.name+'/'+p.stem,len(out),out[:4])
print(n,'models that flicker or are too large'); sys.exit(n>0)
