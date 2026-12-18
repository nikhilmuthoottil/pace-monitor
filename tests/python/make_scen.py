import subprocess, numpy as np, json, sys
R=16000; import os; S=os.environ.get('PACE_DATA','testdata')
def load(f, tempo=1.0):
    af=f'atempo={tempo}' if tempo!=1.0 else 'anull'
    raw=subprocess.run(['ffmpeg','-v','error','-i',f'{S}/real/{f}','-af',af,'-ac','1','-ar',str(R),'-f','s16le','-'],capture_output=True,check=True).stdout
    x=np.frombuffer(raw,dtype=np.int16).astype(np.float32)
    return x/ (np.abs(x).max()+1e-9) * 12000
def gap(s): return np.zeros(int(s*R),np.float32)
def room(x, cond, seed):
    rng=np.random.default_rng(seed)
    if cond=='clean': return x + rng.normal(0,30,len(x))
    # small box room: short reflections, quieter at the wrist, fan or laptop hum
    ir=np.zeros(int(0.25*R)); ir[0]=1
    for d,g in [(0.007,0.6),(0.013,0.45),(0.021,0.35),(0.034,0.25),(0.05,0.15)]: ir[int(d*R)]=g
    tail=rng.normal(0,1,len(ir))*np.exp(-np.arange(len(ir))/(0.06*R))*0.08; ir=ir+tail
    y=np.convolve(x,ir)[:len(x)]*0.18
    pink=np.cumsum(rng.normal(0,1,len(x))); pink-=np.convolve(pink,np.ones(400)/400,'same')
    hum=np.sin(2*np.pi*100*np.arange(len(x))/R)*40
    return y + pink/np.std(pink)*90 + hum + rng.normal(0,20,len(x))
voices={'voiceA':'198-209-0000.hq.ogg','voiceB':'5703-47212-0000.ogg','voiceC':'jfk.wav'}
out={}
for vn,f in voices.items():
    calm=load(f); 
    cal=np.concatenate([gap(1.5),calm,gap(0.7),calm,gap(0.7),calm,gap(1)])
    segs=[('calm',calm,1.0),('pause',gap(1.2),0),('calm',calm,1.0),('pause',gap(1.0),0),
          ('NERVOUS x1.3',load(f,1.3),0),('pause',gap(1.5),0),('calm',calm,1.0),('pause',gap(1.0),0),
          ('a bit quicker x1.15',load(f,1.15),0),('pause',gap(1.2),0),('NERVOUS x1.45',load(f,1.45),0),('pause',gap(1.0),0),('calm',calm,1.0)]
    timeline=[]; parts=[gap(2)]; t=2.0
    for name,x,_ in segs:
        if name!='pause': timeline.append([name,round(t,1),round(t+len(x)/R,1)])
        parts.append(x); t+=len(x)/R
    sess=np.concatenate(parts)
    for cond in ['clean','room']:
        for tag,x in [('cal',cal),('sess',sess)]:
            y=np.clip(room(x,cond,hash(vn+tag)%1000),-32768,32767).astype(np.int16)
            y.tofile(f'{S}/scen/{vn}_{cond}_{tag}.raw')
    out[vn]=timeline
json.dump(out,open(f'{S}/scen/timeline.json','w'),indent=1)
print(json.dumps(out))
