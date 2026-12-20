"""Synthesises every sound effect. Run: python art/sounds.py app/src/main/res/raw"""
import numpy as np, wave, sys
R=44100; rng=np.random.default_rng(7)
T=lambda d: np.arange(int(R*d))/R
def lp(x,fc):
    X=np.fft.rfft(x); f=np.fft.rfftfreq(len(x),1/R); return np.fft.irfft(X/np.sqrt(1+(f/fc)**4),len(x))
def hp(x,fc): return x-lp(x,fc)
def save(n,x,peak=.9):
    x=x/np.abs(x).max()*peak; k=min(400,len(x)); x[-k:]*=np.linspace(1,0,k)
    with wave.open(f"{sys.argv[1]}/{n}.wav","wb") as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(R); w.writeframes((x*32767).astype("<i2").tobytes())
def click(t,d,f0,amp=1,dec=140):
    """metallic click at time d in timeline t"""
    u=np.clip(t-d,0,None); on=t>=d; y=np.zeros_like(t)
    for m,a in((1,1),(1.53,.7),(2.31,.5),(3.7,.35)): y+=a*np.sin(2*np.pi*f0*m*u)*np.exp(-u*dec*m**.5)
    return amp*on*(y*.5+hp(rng.normal(size=len(t)),1500)*np.exp(-u*dec*1.6)*.9)
t=T(.75); n=rng.normal(size=len(t))
shot=hp(n,900)*np.exp(-t*55)*1.6+lp(n,2200)*np.exp(-t*20)*1.5+np.sin(2*np.pi*(55*t+75*(1-np.exp(-t*28))/28*2))*np.exp(-t*15)*1.1
tail=lp(rng.normal(size=len(t)),900)*np.exp(-t*6)*.35*np.minimum(1,t*40)
save("shot",np.tanh((shot+tail)*1.5)+click(t,.06,1900,.12),.97)
t=T(.14); save("dry",click(t,.003,2300,1,120),.6)
t=T(1.75)
scr=lambda a,b,amp: amp*hp(rng.normal(size=len(t)),2500)*np.clip((t-a)*30,0,1)*np.clip((b-t)*30,0,1)
save("reload",click(t,.28,1500,.8)+scr(.3,.5,.12)+scr(.86,1.02,.12)+click(t,1.04,900,1.2,80)+lp(click(t,1.04,300,1,60),900)+click(t,1.40,1300,1.2,70)+click(t,1.45,2000,.6),.8)
t=T(.16); save("hitmark",(np.sin(2*np.pi*1850*t)+.6*np.sin(2*np.pi*2780*t))*np.exp(-t*42)+hp(rng.normal(size=len(t)),3000)*np.exp(-t*160)*.6,.7)
t=T(.35); save("hurt",lp(rng.normal(size=len(t)),500)*np.exp(-t*18)*3+np.sin(2*np.pi*(70*t+60*(1-np.exp(-t*20))/20))*np.exp(-t*12)*1.5,.95)
t=T(.9); save("down",np.sin(2*np.pi*(90*t+130*(1-np.exp(-t*3.5))/3.5))*np.exp(-t*3)+.4*np.sin(2*np.pi*(135*t+195*(1-np.exp(-t*3.5))/3.5))*np.exp(-t*4),.85)
t=T(.1); save("beep",np.sin(2*np.pi*880*t)*np.minimum(1,(.1-t)*60),.5)
t=T(1.0); y=0
for i,f in enumerate((523,659,784,1047)):
    u=np.clip(t-i*.11,0,None); y=y+(t>=i*.11)*(np.sin(2*np.pi*f*u)+.3*np.sin(4*np.pi*f*u))*np.exp(-u*5)
save("win",y,.7)
