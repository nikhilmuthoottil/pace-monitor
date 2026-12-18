import subprocess, numpy as np
R=16000; import os; S=os.environ.get('PACE_DATA','testdata')
def load(f, tempo=1.0):
    af=f'atempo={tempo}' if tempo!=1.0 else 'anull'
    raw=subprocess.run(['ffmpeg','-v','error','-i',f'{S}/real/{f}','-af',af,'-ac','1','-ar',str(R),'-f','s16le','-'],capture_output=True,check=True).stdout
    x=np.frombuffer(raw,dtype=np.int16).astype(np.float64); return x/np.sqrt(np.mean(x[np.abs(x)>500]**2))*3000
def gap(s): return np.zeros(int(s*R))
def reverb(x, rng, strength):
    ir=np.zeros(int(0.3*R)); ir[0]=1
    for d,g in [(0.007,0.6),(0.013,0.45),(0.021,0.35),(0.034,0.25),(0.05,0.15)]: ir[int(d*R)]=g*strength
    ir+=rng.normal(0,1,len(ir))*np.exp(-np.arange(len(ir))/(0.08*R))*0.1*strength
    return np.convolve(x,ir)[:len(x)]
def speaker(x):  # laptop speaker: thin sound
    X=np.fft.rfft(x); f=np.fft.rfftfreq(len(x),1/R); X[(f<350)|(f>5000)]=0; return np.fft.irfft(X,len(x))
def noise(n,rng):
    pink=np.cumsum(rng.normal(0,1,n)); pink-=np.convolve(pink,np.ones(400)/400,'same')
    return pink/np.std(pink)*60 + np.sin(2*np.pi*100*np.arange(n)/R)*25 + rng.normal(0,15,n)
voices={'A':'198-209-0000.hq.ogg','B':'5703-47212-0000.ogg','C':'jfk.wav'}
pairs=[('B','A'),('A','C'),('C','A'),('A','B')]   # (you, interviewer)
for you,intv in pairs:
  for intdb in [-8,-4]:
    rng=np.random.default_rng(hash((you,intv,intdb))%999)
    own=lambda t=1.0: reverb(load(voices[you],t),rng,0.5)
    oth=lambda t=1.0: reverb(speaker(load(voices[intv],t)),rng,1.0)*10**(intdb/20)
    cal=np.concatenate([gap(1.5),own(),gap(0.7),own(),gap(0.7),own(),gap(1)])
    turns=[('INTERVIEWER',oth()),('you calm',own()),('INTERVIEWER fast',oth(1.3)),('you calm',own()),
           ('INTERVIEWER',oth()),('you NERVOUS x1.3',own(1.3)),('INTERVIEWER fast',oth(1.35)),('you calm',own()),('INTERVIEWER',oth()),('you NERVOUS x1.45',own(1.45)),('INTERVIEWER',oth())]
    parts=[gap(2)]; t=2.0; tl=[]
    for name,x in turns:
        tl.append(f'{name}|{t:.1f}|{t+len(x)/R:.1f}'); parts+= [x, gap(1.0)]; t+=len(x)/R+1.0
    sess=np.concatenate(parts)
    tag=f'{you}_vs_{intv}_{intdb}dB'
    for nm,x in [('cal',cal),('sess',sess)]:
        y=np.clip(x+noise(len(x),rng),-32768,32767).astype(np.int16); y.tofile(f'{S}/scen2/{tag}_{nm}.raw')
    open(f'{S}/scen2/{tag}.tl','w').write('\n'.join(tl))
    print(tag, f'{len(sess)/R:.0f}s')
