// Figures: round cones that melt into each other, turned into triangles with marching tetrahedra.
#pragma once
#include "core.h"
struct Prim{V3 a,b,col;float ra,rb,mat,fold;};// fold: depth of the creases in the cloth
struct Body{float k=1,cell=.4f,seed=0,size=1;vector<Prim>p;
 static float cone(V3 p,V3 a,V3 b,float r1,float r2){V3 ba=b-a;float l2=dot(ba,ba),rr=r1-r2,a2=l2-rr*rr;if(l2<1e-8f||a2<=0)return min(len(p-a)-r1,len(p-b)-r2);float il2=1/l2;V3 pa=p-a;float y=dot(pa,ba),z=y-l2;V3 q=pa*l2-ba*y;float x2=dot(q,q),y2=y*y*l2,z2=z*z*l2;float k=(rr<0?-1.f:1.f)*rr*rr*x2;if((z<0?-1:1)*a2*z2>k)return sqrtf(x2+z2)*il2-r2;if((y<0?-1:1)*a2*y2<k)return sqrtf(x2+y2)*il2-r1;return (sqrtf(x2*a2*il2)+y*rr)*il2-r1;}
 float at(V3 q,int*best=nullptr)const{float d=1e9f,m=1e9f;int bi=0;for(size_t i=0;i<p.size();i++){auto&c=p[i];float e=cone(q,c.a,c.b,c.ra,c.rb);if(c.fold>0&&e<c.fold*3){float w=1/size;e+=c.fold*(fbm(V3(q.x*.50f*w,q.y*.50f*w,q.z*.85f*w)+V3(seed*31),2)-.5f)*2;}if(e<m){m=e;bi=i;}float h=sat(.5f+.5f*(d-e)/k);d=i?mixf(d,e,h)-k*h*(1-h):e;}if(best)*best=bi;return d;}
 template<class F>void mesh(F emit)const{Box b;for(auto&c:p){b.add(c.a-V3(c.ra+1));b.add(c.a+V3(c.ra+1));b.add(c.b-V3(c.rb+1));b.add(c.b+V3(c.rb+1));}V3 s=b.hi-b.lo;float ce=max(cell,max(s.x,max(s.y,s.z))/150);int nx=s.x/ce+2,ny=s.y/ce+2,nz=s.z/ce+2;auto P=[&](int i,int j,int l){return b.lo+V3(i*ce,j*ce,l*ce);};
  // coarse blocks first, most of the box is empty
  const int G=5;vector<float>f((size_t)nx*ny*nz,1e3f);auto id=[&](int i,int j,int l){return ((size_t)l*ny+j)*nx+i;};float reach=G*ce*.9f+k+.6f;for(int l=0;l<nz;l+=G)for(int j=0;j<ny;j+=G)for(int i=0;i<nx;i+=G){float d=at(P(i,j,l)+V3((G-1)*ce*.5f));if(fabsf(d)>reach*1.75f){for(int c=l;c<min(nz,l+G);c++)for(int e=j;e<min(ny,j+G);e++)for(int g=i;g<min(nx,i+G);g++)f[id(g,e,c)]=d;continue;}for(int c=l;c<min(nz,l+G);c++)for(int e=j;e<min(ny,j+G);e++)for(int g=i;g<min(nx,i+G);g++)f[id(g,e,c)]=at(P(g,e,c));}
  static const int TT[6][4]={{0,5,1,6},{0,1,2,6},{0,2,3,6},{0,3,7,6},{0,7,4,6},{0,4,5,6}};static const int CO[8][3]={{0,0,0},{1,0,0},{1,1,0},{0,1,0},{0,0,1},{1,0,1},{1,1,1},{0,1,1}};
  auto nrm=[&](V3 q){float e=ce*.5f;return norm(V3(at(q+V3(e,0,0))-at(q-V3(e,0,0)),at(q+V3(0,e,0))-at(q-V3(0,e,0)),at(q+V3(0,0,e))-at(q-V3(0,0,e))));};
  for(int l=0;l+1<nz;l++)for(int j=0;j+1<ny;j++)for(int i=0;i+1<nx;i++){float v[8];int neg=0;for(int c=0;c<8;c++){v[c]=f[id(i+CO[c][0],j+CO[c][1],l+CO[c][2])];neg+=v[c]<0;}if(!neg||neg==8)continue;for(auto&t:TT){int in[4],ou[4],a=0,o=0;for(int c:t)if(v[c]<0)in[a++]=c;else ou[o++]=c;if(!a||a==4)continue;auto E=[&](int x,int y){V3 p0=P(i+CO[x][0],j+CO[x][1],l+CO[x][2]),p1=P(i+CO[y][0],j+CO[y][1],l+CO[y][2]);float w=v[x]/(v[x]-v[y]);return mix(p0,p1,clampf(w,0,1));};
    auto T=[&](V3 x,V3 y,V3 z){if(len(cross(y-x,z-x))<1e-9f)return;V3 q[3]={x,y,z},m[3];for(int c=0;c<3;c++)m[c]=nrm(q[c]);int bi;at((x+y+z)*(1/3.f),&bi);emit(q,m,p[bi]);};
    if(a==1)T(E(in[0],ou[0]),E(in[0],ou[1]),E(in[0],ou[2]));else if(a==3)T(E(in[0],ou[0]),E(in[1],ou[0]),E(in[2],ou[0]));else{V3 q0=E(in[0],ou[0]),q1=E(in[0],ou[1]),q2=E(in[1],ou[1]),q3=E(in[1],ou[0]);T(q0,q1,q2);T(q0,q2,q3);}}}}
};
