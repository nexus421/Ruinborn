// Small path tracer: vectors, noise, bounding volume hierarchy, instances
#pragma once
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <cstdint>
#include <cstring>
#include <vector>
#include <array>
#include <string>
#include <algorithm>
#include <functional>
#include <immintrin.h>
#include <omp.h>
using namespace std;
struct V3{float x,y,z;V3(float a=0):x(a),y(a),z(a){}V3(float a,float b,float c):x(a),y(b),z(c){}
 float operator[](int i)const{return (&x)[i];}float&operator[](int i){return (&x)[i];}};
static inline V3 operator+(V3 a,V3 b){return{a.x+b.x,a.y+b.y,a.z+b.z};}
static inline V3 operator-(V3 a,V3 b){return{a.x-b.x,a.y-b.y,a.z-b.z};}
static inline V3 operator*(V3 a,V3 b){return{a.x*b.x,a.y*b.y,a.z*b.z};}
static inline V3 operator*(V3 a,float s){return{a.x*s,a.y*s,a.z*s};}
static inline V3 operator*(float s,V3 a){return a*s;}
static inline V3 operator-(V3 a){return{-a.x,-a.y,-a.z};}
static inline V3&operator+=(V3&a,V3 b){a=a+b;return a;}
static inline float dot(V3 a,V3 b){return a.x*b.x+a.y*b.y+a.z*b.z;}
static inline V3 cross(V3 a,V3 b){return{a.y*b.z-a.z*b.y,a.z*b.x-a.x*b.z,a.x*b.y-a.y*b.x};}
static inline float len(V3 a){return sqrtf(dot(a,a));}
static inline V3 norm(V3 a){float l=len(a);return l>1e-12f?a*(1/l):V3(0,0,1);}
static inline float clampf(float x,float a,float b){return x<a?a:x>b?b:x;}
static inline float sat(float x){return clampf(x,0,1);}
static inline float mixf(float a,float b,float t){return a+(b-a)*t;}
static inline V3 mix(V3 a,V3 b,float t){return a+(b-a)*t;}
static inline float smooth(float a,float b,float x){float t=sat((x-a)/(b-a));return t*t*(3-2*t);}
static inline float lum(V3 c){return .2126f*c.x+.7152f*c.y+.0722f*c.z;}
struct Rng{uint64_t s;uint64_t inc;Rng(uint64_t a=1,uint64_t b=1){s=0;inc=(b<<1)|1;u32();s+=a;u32();}
 uint32_t u32(){uint64_t o=s;s=o*6364136223846793005ULL+inc;uint32_t x=((o>>18)^o)>>27;uint32_t r=o>>59;return (x>>r)|(x<<((-r)&31));}
 float f(){return (u32()>>8)*(1.f/16777216.f);} float r(float a,float b){return a+(b-a)*f();} int i(int n){return u32()%n;}};
static inline float h3(int x,int y,int z){uint32_t h=(uint32_t)x*0x8da6b343u^(uint32_t)y*0xd8163841u^(uint32_t)z*0xcb1ab31fu;h^=h>>13;h*=0x5bd1e995u;h^=h>>15;h*=0x2c1b3c6du;h^=h>>12;return (h>>8)*(1.f/16777216.f);}
static inline float vn(V3 p){float fx=floorf(p.x),fy=floorf(p.y),fz=floorf(p.z);int X=fx,Y=fy,Z=fz;float a=p.x-fx,b=p.y-fy,c=p.z-fz;
 a=a*a*a*(a*(a*6-15)+10);b=b*b*b*(b*(b*6-15)+10);c=c*c*c*(c*(c*6-15)+10);
 float x00=mixf(h3(X,Y,Z),h3(X+1,Y,Z),a),x10=mixf(h3(X,Y+1,Z),h3(X+1,Y+1,Z),a),x01=mixf(h3(X,Y,Z+1),h3(X+1,Y,Z+1),a),x11=mixf(h3(X,Y+1,Z+1),h3(X+1,Y+1,Z+1),a);
 return mixf(mixf(x00,x10,b),mixf(x01,x11,b),c);}
static inline float fbm(V3 p,int o=4){float s=0,a=.5f,n=0;for(int i=0;i<o;i++){s+=a*vn(p);n+=a;a*=.5f;p=V3(p.y*2.03f+7.1f,p.z*2.01f+3.7f,p.x*2.02f+1.9f);}return s/n;}
static inline void worley(V3 p,float&f1,float&f2,float&id){int X=floorf(p.x),Y=floorf(p.y),Z=floorf(p.z);f1=f2=9;id=0;for(int i=-1;i<2;i++)for(int j=-1;j<2;j++)for(int k=-1;k<2;k++){
 int a=X+i,b=Y+j,c=Z+k;V3 q(a+h3(a,b,c),b+h3(a+91,b,c),c+h3(a,b+57,c));float d=len(q-p);if(d<f1){f2=f1;f1=d;id=h3(a,b,c+13);}else if(d<f2)f2=d;}}

struct Node{float lo[3];int a;float hi[3];int n;};
struct Box{V3 lo{1e30f},hi{-1e30f};void add(V3 p){for(int i=0;i<3;i++){lo[i]=min(lo[i],p[i]);hi[i]=max(hi[i],p[i]);}}void add(const Box&b){for(int i=0;i<3;i++){lo[i]=min(lo[i],b.lo[i]);hi[i]=max(hi[i],b.hi[i]);}}
 float area()const{V3 d=hi-lo;if(d.x<0)return 0;return d.x*d.y+d.y*d.z+d.z*d.x;}};
struct Bvh{vector<Node>nd;vector<int>idx;
 void build(const vector<Box>&b){int n=b.size();idx.resize(n);for(int i=0;i<n;i++)idx[i]=i;nd.clear();nd.reserve(n*2+2);nd.push_back({});nd.push_back({});if(n)rec(0,0,n,b,0);}
 void rec(int ni,int s,int e,const vector<Box>&b,int depth){Box bb,cb;for(int i=s;i<e;i++){bb.add(b[idx[i]]);cb.add((b[idx[i]].lo+b[idx[i]].hi)*.5f);}
  Node&N=nd[ni];for(int k=0;k<3;k++){N.lo[k]=bb.lo[k];N.hi[k]=bb.hi[k];}int n=e-s;
  auto leaf=[&]{nd[ni].a=s;nd[ni].n=n;};if(n<=2||depth>58){leaf();return;}
  const int B=16;float best=1e30f;int ax=-1,sp=0;V3 cd=cb.hi-cb.lo;
  for(int k=0;k<3;k++){if(cd[k]<1e-7f)continue;Box bx[B];int c[B]={0};float sc=B/cd[k]*.9999f;for(int i=s;i<e;i++){auto&q=b[idx[i]];int j=((q.lo[k]+q.hi[k])*.5f-cb.lo[k])*sc;j=min(max(j,0),B-1);bx[j].add(q);c[j]++;}
   float ra[B];int rc[B];Box r;int cc=0;for(int j=B-1;j>0;j--){r.add(bx[j]);cc+=c[j];ra[j]=r.area();rc[j]=cc;}Box l;cc=0;for(int j=0;j<B-1;j++){l.add(bx[j]);cc+=c[j];if(!cc||!rc[j+1])continue;float cost=l.area()*cc+ra[j+1]*rc[j+1];if(cost<best){best=cost;ax=k;sp=j;}}}
  if(ax<0){leaf();return;}if(n<=4&&best+.6f*bb.area()>=bb.area()*n){leaf();return;}
  float sc=B/cd[ax]*.9999f;auto it=partition(idx.begin()+s,idx.begin()+e,[&](int t){auto&q=b[t];int j=((q.lo[ax]+q.hi[ax])*.5f-cb.lo[ax])*sc;return min(max(j,0),B-1)<=sp;});int m=it-idx.begin();if(m==s||m==e){leaf();return;}
  int c=nd.size();nd.push_back({});nd.push_back({});nd[ni].a=c;nd[ni].n=0;rec(c,s,m,b,depth+1);rec(c+1,m,e,b,depth+1);}
};
struct Tri{V3 v,e1,e2;int id;};
struct Mesh{vector<V3>v,n;vector<array<int,3>>f;vector<uint8_t>m;vector<float>s;Bvh bvh;vector<Tri>tr;Box bb;bool sm=false;
 int vert(V3 p){v.push_back(p);return v.size()-1;}
 void tri(int a,int b,int c,uint8_t mat,float seed=0){f.push_back({a,b,c});m.push_back(mat);s.push_back(seed);}
 void quad(V3 a,V3 b,V3 c,V3 d,uint8_t mat,float seed=0){int i=v.size();v.push_back(a);v.push_back(b);v.push_back(c);v.push_back(d);tri(i,i+1,i+2,mat,seed);tri(i,i+2,i+3,mat,seed);}
 void smoothN(){n.assign(v.size(),V3(0));for(auto&t:f){V3 g=cross(v[t[1]]-v[t[0]],v[t[2]]-v[t[0]]);for(int k:t)n[k]+=g;}for(auto&q:n)q=norm(q);sm=true;}
 void finish(){vector<Box>b(f.size());for(size_t i=0;i<f.size();i++){for(int k:f[i])b[i].add(v[k]);bb.add(b[i]);}bvh.build(b);tr.resize(f.size());for(size_t i=0;i<f.size();i++){int t=bvh.idx[i];auto&q=f[t];tr[i]={v[q[0]],v[q[1]]-v[q[0]],v[q[2]]-v[q[0]],t};}}
};
struct M34{V3 x,y,z,t;V3 p(V3 a)const{return x*a.x+y*a.y+z*a.z+t;}V3 d(V3 a)const{return x*a.x+y*a.y+z*a.z;}
 M34 inv()const{V3 a=cross(y,z),b=cross(z,x),c=cross(x,y);float D=1/dot(x,a);a=a*D;b=b*D;c=c*D;M34 r;r.x={a.x,b.x,c.x};r.y={a.y,b.y,c.y};r.z={a.z,b.z,c.z};r.t=V3(-dot(a,t),-dot(b,t),-dot(c,t));return r;}};
struct Inst{int mesh;M34 m,i;float seed;int mat;bool shadow;};
struct Hit{float t=1e30f;int inst=-1,tri=-1;float u,v;};
struct Scene{vector<Mesh*>me;vector<Inst>in;Bvh tl;vector<int>ord;
 int add(Mesh*m){m->finish();me.push_back(m);return me.size()-1;}
 void put(int mesh,M34 m,float seed=0,int mat=-1,bool sh=true){in.push_back({mesh,m,m.inv(),seed,mat,sh});}
 void finish(){vector<Box>b(in.size());for(size_t i=0;i<in.size();i++){auto&q=me[in[i].mesh]->bb;for(int k=0;k<8;k++)b[i].add(in[i].m.p(V3(k&1?q.hi.x:q.lo.x,k&2?q.hi.y:q.lo.y,k&4?q.hi.z:q.lo.z)));}tl.build(b);}
 static inline float bx(const Node&n,__m128 o,__m128 id,float tm){__m128 l=_mm_loadu_ps(n.lo),h=_mm_loadu_ps(n.hi);__m128 a=_mm_mul_ps(_mm_sub_ps(l,o),id),b=_mm_mul_ps(_mm_sub_ps(h,o),id);__m128 mn=_mm_min_ps(a,b),mx=_mm_max_ps(a,b);
  float A[4],B[4];_mm_storeu_ps(A,mn);_mm_storeu_ps(B,mx);float t0=max(max(A[0],A[1]),max(A[2],0.f)),t1=min(min(B[0],B[1]),min(B[2],tm));return t0<=t1*1.0000004f?t0:1e30f;}
 template<bool ANY>bool mesh(const Mesh&M,V3 o,V3 d,Hit&h)const{V3 iv(1/(fabsf(d.x)<1e-12f?1e-12f:d.x),1/(fabsf(d.y)<1e-12f?1e-12f:d.y),1/(fabsf(d.z)<1e-12f?1e-12f:d.z));__m128 O=_mm_setr_ps(o.x,o.y,o.z,0),I=_mm_setr_ps(iv.x,iv.y,iv.z,0);
  struct S{int n;float t;}st[64];int sp=0;const Node*N=M.bvh.nd.data();if(bx(N[0],O,I,h.t)>=1e30f)return false;int c=0;bool got=false;
  for(;;){const Node&n=N[c];if(n.n){for(int i=n.a;i<n.a+n.n;i++){const Tri&T=M.tr[i];V3 p=cross(d,T.e2);float det=dot(T.e1,p);if(fabsf(det)<1e-14f)continue;float id=1/det;V3 s=o-T.v;float u=dot(s,p)*id;if(u<0||u>1)continue;V3 q=cross(s,T.e1);float v=dot(d,q)*id;if(v<0||u+v>1)continue;float t=dot(T.e2,q)*id;if(t>0&&t<h.t){h.t=t;h.u=u;h.v=v;h.tri=T.id;got=true;if(ANY)return true;}}}
   else{float a=bx(N[n.a],O,I,h.t),b=bx(N[n.a+1],O,I,h.t);int x=n.a,y=n.a+1;if(b<a){swap(a,b);swap(x,y);}if(a<1e30f){if(b<1e30f)st[sp++]={y,b};c=x;continue;}}
   for(;;){if(!sp)return got;--sp;if(st[sp].t<h.t){c=st[sp].n;break;}}}}
 template<bool ANY>bool trace(V3 o,V3 d,Hit&h)const{V3 iv(1/(fabsf(d.x)<1e-12f?1e-12f:d.x),1/(fabsf(d.y)<1e-12f?1e-12f:d.y),1/(fabsf(d.z)<1e-12f?1e-12f:d.z));__m128 O=_mm_setr_ps(o.x,o.y,o.z,0),I=_mm_setr_ps(iv.x,iv.y,iv.z,0);
  struct S{int n;float t;}st[96];int sp=0;const Node*N=tl.nd.data();if(bx(N[0],O,I,h.t)>=1e30f)return false;int c=0;bool got=false;
  for(;;){const Node&n=N[c];if(n.n){for(int i=n.a;i<n.a+n.n;i++){int k=tl.idx[i];const Inst&q=in[k];if(ANY&&!q.shadow)continue;if(mesh<ANY>(*me[q.mesh],q.i.p(o),q.i.d(d),h)){h.inst=k;got=true;if(ANY)return true;}}}
   else{float a=bx(N[n.a],O,I,h.t),b=bx(N[n.a+1],O,I,h.t);int x=n.a,y=n.a+1;if(b<a){swap(a,b);swap(x,y);}if(a<1e30f){if(b<1e30f)st[sp++]={y,b};c=x;continue;}}
   for(;;){if(!sp)return got;--sp;if(st[sp].t<h.t){c=st[sp].n;break;}}}}
};
