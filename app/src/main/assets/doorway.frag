#version 300 es
// The doorway, lit for real: every pixel asks how much of the light behind the doors it can see.
// Shared by the app (DoorwayRenderer.kt) and the design prototype (docs/design/prototype).
//   uFloorY  where the wall meets the floor, -1 bottom to 1 top    uZoom  size of the scene    uPan  sideways, in the same units
//   uOpen    0 shut to 1 open    uJ  sample offset, a new one each pass    uQ  1 for the still picture, 0 while moving
precision highp float;
uniform vec2 uRes; uniform float uOpen, uPar, uAmb, uSunX, uSunY, uHaze, uExpo, uJ, uFloorY, uZoom, uPan, uQ, uTop;
uniform vec3 uWall, uFloor, uDoor, uSun, uSky, uAmbC;
out vec4 o;
const float W=.56, H0=1.26, T=.20; const float PI=3.14159265;
float cT,sT,bA; // door angle and bounce, worked out once per pixel
float hash(vec2 p){vec3 q=fract(vec3(p.xyx)*.1031);q+=dot(q,q.yzx+33.33);return fract((q.x+q.y)*q.z);}
float ign(vec2 p){return fract(52.9829189*fract(dot(p,vec2(.06711056,.00583715))));}
float vn(vec2 p){vec2 i=floor(p),f=fract(p);f=f*f*(3.-2.*f);return mix(mix(hash(i),hash(i+vec2(1,0)),f.x),mix(hash(i+vec2(0,1)),hash(i+vec2(1,1)),f.x),f.y);}
float fbm(vec2 p){float a=.5,s=0.;for(int i=0;i<5;i++){s+=a*vn(p);p=p*2.03+17.1;a*=.5;}return s;}
float arch(float x){x=abs(x);if(x>W)return -1.;return H0+sqrt(max(0.,W*W-x*x));}
float cr(vec2 a,vec2 b){return a.x*b.y-a.y*b.x;}
float leaf(vec3 ro,vec3 rd,float s,out float u){vec2 h=vec2(s*W,0.),d=vec2(-s*cT,-sT);float k=cr(rd.xz,d);u=0.;if(abs(k)<1e-5)return 1e9;
  float t=cr(h-ro.xz,d)/k;u=cr(h-ro.xz,rd.xz)/k;float y=ro.y+t*rd.y;if(t<1e-3||u<0.||u>W-.0015||y<0.||y>arch(W-u))return 1e9;return t;}
float vis(vec3 p,vec3 l){if(l.z>-1e-3)return 0.;float u;if(p.z>T){vec3 a=p+l*((T-p.z)/l.z);if(a.y<0.||a.y>arch(a.x))return 0.;}
  if(p.z>0.){vec3 b=p-l*(p.z/l.z);if(b.y<0.||b.y>arch(b.x))return 0.;}
  if(leaf(p,l,1.,u)<1e8||leaf(p,l,-1.,u)<1e8)return 0.;return 1.;}
vec3 sunDir(){return normalize(vec3(uSunX,uSunY,-1.));}
vec3 direct(vec3 p,vec3 n,float j,int N){vec3 L=sunDir(),bx=normalize(cross(L,vec3(0,1,0))),by=cross(bx,L);float s=0.,k=0.;
  for(int i=0;i<N;i++){float f=(float(i)+j)/float(N),a=6.2831*(float(i)*.618034+j),r=sqrt(f)*.052;s+=vis(p,normalize(L+bx*r*cos(a)+by*r*sin(a)));
    if((i&1)==1)continue;vec3 q=vec3((fract(float(i)*.7548+j)-.5)*4.4,fract(float(i)*.5698+j*1.7)*3.6,-2.6)-p;float d2=dot(q,q);vec3 l=q/sqrt(d2);k+=vis(p,l)*max(0.,dot(n,l))*max(0.,-l.z)*15.8/(PI*d2);}
  return uSun*(s/float(N))*max(0.,dot(n,L))+uSky*k*2./float(N);}
vec3 inside(vec3 ro,vec3 rd){float tb=(-4.6-ro.z)/rd.z,tf=rd.y<0.?-ro.y/rd.y:1e9;vec3 warm=uSun*.150+uSky*.20,cool=uSky*.50+uSun*.030;
  if(tf<tb){vec3 p=ro+rd*tf;float d=smoothstep(0.,-4.6,p.z);return mix(warm*1.35,warm*.92,d)*(1.-.10*abs(p.x));}
  vec3 p=ro+rd*tb;float v=clamp(p.y/2.7,0.,1.);vec3 c=mix(warm*1.02,cool,smoothstep(0.,1.,v));float g=exp(-1.1*length(vec2(p.x*.55,p.y-.75)));c+=uSun*.30*exp(-9.*dot(vec2(p.x-.12,p.y-1.05),vec2(p.x-.12,p.y-1.05)));return c*(.78+.42*g)*(1.-.10*smoothstep(.05,0.,p.y));}
vec3 tint(vec3 a){return mix(a,vec3(dot(a,vec3(.3,.55,.15))),.72);}
float bounceAmt(){return bA;}
vec3 wallCol(vec3 p){float tex=fbm(p.xy*vec2(2.1,2.6)),fine=fbm(p.xy*38.);vec3 alb=uWall*(.90+.20*tex)*(.965+.07*fine);
  float d=length(vec3(p.x*.9,p.y*.72,0.)-vec3(0.,0.,.9));float b=bounceAmt()/(1.+1.7*d*d)*(1.-uTop*smoothstep(1.25,2.35,p.y+.10*abs(p.x)));
  float e=max(0.,1.-abs(p.x)/3.2);return alb*uAmbC*uAmb*(.62+.38*e)*(.80+.20*smoothstep(3.4,0.,p.y))+tint(alb)*(uSun*.40+uSky*.55)*b;}
vec3 shadeLeaf(vec3 p,float s,float u,float j){float th=uOpen*1.42;vec3 n=vec3(-s*sT,0.,cT);float g=fbm(vec2(u*46.,p.y*1.2)+s*9.),top=arch(W-u);
  vec3 alb=uDoor*(.86+.28*g);float ins=min(min(u-.055,W-u-.045),min(p.y-.10,top-p.y-.075));float line=smoothstep(.0050,.0,abs(ins));float inner=smoothstep(0.,.02,ins);
  float edge=smoothstep(.010,0.,W-u)*smoothstep(0.,.02,uOpen);vec3 amb=uAmbC*uAmb*(.55+.3*smoothstep(2.,0.,p.y))*(1.-.10*inner);
  vec3 bnc=(uSun*.42+uSky*.5)*bounceAmt()*.42*max(.2,n.z)/(1.+.8*p.y*p.y);float graze=pow(max(0.,sin(th)),1.5)*(.10+.55*pow(u/W,2.));
  vec3 c=alb*(amb+bnc+(uSky*1.1+uSun*.35)*graze);c*=1.-.45*line;c+=(uSun*.8+uSky)*edge*.8;
  c+=(uSun*.16+uSky*.35)*(1.-smoothstep(0.,.05,uOpen))*(exp(-(W-u)*150.)*.55+exp(-p.y*110.)*1.1);
  // a slim pull on each leaf, catching the light
  float px=((W-u)-.050)/.0075,py=(p.y-.86)/.105,pull=smoothstep(1.2,.8,max(abs(px),abs(py))),shade=smoothstep(1.6,.6,max(abs(px-1.1),abs(py+.06)));
  c*=1.-.35*shade*(1.-pull);c=mix(c,(uSun*.17+uSky*.24+uAmbC*uAmb*.55)*vec3(1.,.90,.72)*(.85+.25*py),pull*.95);return c;}
vec3 trace(vec3 ro,vec3 rd,float j,bool refl){float tw=(T-ro.z)/rd.z;vec3 p=ro+rd*tw;if(p.y>arch(p.x))return wallCol(p);
  vec3 q=ro+rd*(-ro.z/rd.z);if(q.y>arch(q.x)||q.y<0.){float a=0.,b=1.;for(int i=0;i<7;i++){float m=.5*(a+b);vec3 r=mix(p,q,m);if(r.y>arch(r.x))b=m;else a=m;}vec3 r=mix(p,q,a);
    vec3 n=r.y<H0?vec3(-sign(r.x),0.,0.):normalize(vec3(-r.x,-(r.y-H0),0.));vec3 lit=refl?uSky*.5*bounceAmt():direct(r+n*.002,n,j,refl?4:10);return uWall*(uAmbC*uAmb*.42+lit*1.5+(uSun*.42+uSky*.5)*bounceAmt()*.3);}
  float u1,u2;float t1=leaf(ro,rd,1.,u1),t2=leaf(ro,rd,-1.,u2);if(min(t1,t2)<1e8){bool r=t1<t2;return shadeLeaf(ro+rd*min(t1,t2),r?1.:-1.,r?u1:u2,j);}return inside(ro,rd);}
void main(){float th0=uOpen*1.42;cT=cos(th0);sT=sin(th0);bA=pow(clamp(1.-cT,0.,1.),.8)*.9+.03*step(.002,uOpen);int nf=uQ>.5?28:10,nr=uQ>.5?6:3,nh=uQ>.5?20:9;vec2 uv=(gl_FragCoord.xy+vec2(fract(uJ*7.31),fract(uJ*3.17))-.5-.5*uRes)/(.5*uRes.y);float j=fract(ign(gl_FragCoord.xy)+uJ);
  vec3 ro=vec3(uPar*.35,1.22,6.);vec3 rd=normalize(vec3((uv.x-uPan)/uZoom-uPar*.146,(uv.y-uFloorY)/uZoom-.526,-2.50));
  float tf=rd.y<0.?-ro.y/rd.y:1e9,tw=(T-ro.z)/rd.z;vec3 c;
  if(tf<tw){vec3 p=ro+rd*tf;float tx=fbm(p.xz*3.1),fi=fbm(p.xz*44.);vec3 alb=uFloor*(.90+.2*tx)*(.95+.1*fi);
    float ao=.55+.45*smoothstep(0.,.55,p.z-T);vec3 lit=direct(p,vec3(0,1,0),j,nf);c=alb*uAmbC*uAmb*ao+tint(alb)*lit*smoothstep(4.3,1.1,p.z);
    vec3 rr=vec3(0.);for(int i=0;i<nr;i++){float f=(float(i)+j)/float(nr),a=6.2831*(float(i)*.618+j);vec3 r=normalize(vec3(rd.x,-rd.y,rd.z)+vec3(cos(a)*.012,sin(a)*.055,0.)*sqrt(f)+vec3(0.,(fi-.5)*.03,0.));rr+=trace(p+vec3(0,.001,0),r,j,true);}
    float fr=.045+.60*pow(1.+rd.y,5.);c=c*(1.-fr)+rr/float(nr)*fr;}
  else c=trace(ro,rd,j,false);
  float tm=min(tf,tw),hz=0.;vec3 L=sunDir();for(int i=0;i<nh;i++){float t=mix(2.2,tm,(float(i)+j)/float(nh));vec3 p=ro+rd*t;hz+=vis(p,L)*exp(-.22*(p.z));}
  c+=uSun*hz/float(nh)*uHaze*(tm-2.2)*.22*smoothstep(0.,.12,uOpen);
  vec2 dq=(ro+rd*tw).xy-vec2(0.,1.);float gl=exp(-1.55*length(dq*vec2(1.25,.72)));c+=(uSun*.35+uSky*.5)*gl*bounceAmt()*uHaze*.75*(1.-uTop*smoothstep(1.4,2.3,(ro+rd*tw).y));
  vec2 vg=uv*vec2(.414*uRes.y/uRes.x,.62);c*=uExpo*(1.-.20*dot(vg,vg));
  c=(c*(2.51*c+.03))/(c*(2.43*c+.59)+.14);c=pow(clamp(c,0.,1.),vec3(1./2.2));c+=(hash(gl_FragCoord.xy+uJ*61.)-.5)*.034;
  o=vec4(c,1.);}
