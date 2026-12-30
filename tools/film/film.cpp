// Film camera for the path tracer of the sprites: perspective, lens, haze, small lights, glass one can look through and motion blur. All materials come
// from tools/sprites/raytracer. Reads one frame from stdin (written by frame.py), writes one RGB picture to stdout.
#define main sprites_main
#include "../sprites/raytracer/tracer.cpp"
#undef main

static const int CLEAR = 60;                       // "clear" in frame.py: a window

struct Camera { V3 eye, fw, rt, up; float fov; };
struct Light { V3 p, c, d; float r, in, out; };    // a small bright ball, with [out] > -1 a spot light in the direction d
struct Group { M34 m, i, m2; };                    // things that move together: from their own space into the world, now and at the end of the exposure

struct Puff { V3 p, c; float r, thick, seed; };    // a ball of smoke or dust without an edge

static vector<Light> LIGHTS;
static vector<Puff> PUFFS;
static vector<Group> GROUPS;
static vector<uint16_t> GROUP_OF;
static V3 sunDir, sunCol, zenith, horizon, glowCol, groundCol;
static float fogThick, fogHigh, fogFrom, cloudy;

static V3 heaven(V3 d) {
  float s = sat(dot(d, sunDir));
  float z = d.z < 0 ? 0 : d.z;
  V3 c = mix(horizon, zenith, powf(sat(z * 1.25f), .55f));
  if (cloudy > 0 && d.z > .015f) {
    V3 q(d.x / (d.z + .16f) * 1.3f, d.y / (d.z + .16f) * 1.3f, 3.1f);
    float k = smooth(.46f, .74f, fbm(q + V3(fbm(q * 1.7f, 3), 0, 0) * .9f, 5)) * cloudy * smooth(.015f, .12f, d.z);
    V3 lit = mix(horizon * 1.05f, glowCol, .30f + .55f * s * s);
    c = mix(c, mix(zenith * .85f, lit, .55f), k);
  }
  c += glowCol * (.55f * powf(s, 5) + .9f * powf(s, 60)) * (d.z > -.02f ? 1.f : 0.f);
  if (d.z < 0) c = mix(c, groundCol, sat(-d.z * 9));
  return c;
}

// The haze is thicker near the ground.
static float haze(V3 o, V3 d, float t) {
  float a = max(0.f, t - fogFrom);
  if (a <= 0) return 0;
  float z0 = max(0.f, o.z + d.z * (t - a)), z1 = max(0.f, o.z + d.z * t);
  float k = fabsf(z1 - z0) < 1 ? expf(-z0 / fogHigh) : fogHigh * (expf(-min(z0, z1) / fogHigh) - expf(-max(z0, z1) / fogHigh)) / fabsf(z1 - z0);
  return 1 - expf(-a * fogThick * k);
}
static V3 hazeColor(V3 d) { V3 f = norm(V3(d.x, d.y, max(.03f, d.z * .4f))); float s = sat(dot(f, sunDir)); return mix(horizon, zenith, .18f) + glowCol * (.40f * powf(s, 4)); }

static bool isClear(const Hit&h) { return h.inst == solidInst && TR[h.tri].mat == CLEAR; }

// Share of the light that gets from o along d until t.
static float open(V3 o, V3 d, float t) {
  Hit any; any.t = t;
  if (!S.trace<true>(o, d, any)) return 1;
  if (!isClear(any)) return 0;
  float k = 1;
  for (int i = 0; i < 8; i++) {
    Hit h; h.t = t;
    if (!S.trace<false>(o, d, h)) return k;
    if (!isClear(h)) return 0;
    k *= .84f; o += d * (h.t + .01f); t -= h.t + .01f;
    if (t <= 0) return k;
  }
  return 0;
}

static void look(const Hit&h, V3 o, V3 d, Sf&s, int&g) {
  g = h.inst == solidInst ? GROUP_OF[h.tri] : 0;
  if (!g) { shade(h, o, d, s); return; }
  // Patterns stick to whatever moves: they are computed in its own space.
  const Group&q = GROUPS[g];
  shade(h, q.i.p(o), q.i.d(d), s);
  s.P = q.m.p(s.P); s.N = norm(q.m.d(s.N)); s.Ng = norm(q.m.d(s.Ng));
}

// All puffs between o and o + d * t. They melt into each other, so their order does not matter. Returns the share of the light that gets through.
static float smoke(V3 o, V3 d, float t, V3&add) {
  float deep = 0; V3 sum(0);
  for (const Puff&q : PUFFS) {
    V3 v = q.p - o; float m = dot(v, d), e = dot(v, v) - m * m, R = q.r * q.r;
    if (e >= R) continue;
    float half = sqrtf(R - e), a = max(0.f, m - half), b = min(t, m + half);
    if (b <= a) continue;
    float near2 = 1 - e / R, k = q.thick * (b - a) / q.r * near2 * .55f;      // thin towards its edge
    if (k < .004f) continue;
    V3 p = o + d * ((a + b) * .5f);
    k *= .15f + 1.7f * smooth(.34f, .74f, fbm(p * (2.3f / q.r) + V3(q.seed * 57), 4));
    V3 lit = horizon * .50f + zenith * .55f + sunCol * (.16f + .30f * sat(dot(d, sunDir)));
    for (auto&l : LIGHTS) { V3 w = l.p - p; float s = dot(w, w); lit += l.c * ((l.out > -1 ? smooth(l.out, l.in, -dot(norm(w), l.d)) : 1.f) * .11f / (s + l.r * l.r + 60)); }
    deep += k; sum += q.c * lit * k;
  }
  if (deep <= 0) return 1;
  float through = expf(-deep); add = sum * ((1 - through) / deep);
  return through;
}

struct First { V3 alb{0}, nor{0, 0, 1}, pos{0}; float dist = 1e5f; int group = -1; };

static V3 path(V3 o, V3 d, Rng&r, First&f) {
  V3 L(0), T(1);
  int dep = 0;
  bool seen = false;
  for (int step = 0; step < 16 && dep < 5; step++) {
    Hit h; bool hit = S.trace<false>(o, d, h);
    if (!dep && !PUFFS.empty()) { V3 add(0); float k = smoke(o, d, hit ? h.t : 1e5f, add); L += T * add; T = T * k; }
    if (!hit) {
      V3 k = heaven(d);
      if (!seen) { f.alb = V3(min(1.f, k.x), min(1.f, k.y), min(1.f, k.z)) * .5f; seen = true; }
      L += T * k;
      break;
    }
    if (!dep) { float a = haze(o, d, h.t); L += T * hazeColor(d) * a; T = T * (1 - a); }
    if (isClear(h)) {
      V3 n = norm(cross(TR[h.tri].v[1] - TR[h.tri].v[0], TR[h.tri].v[2] - TR[h.tri].v[0]));
      if (int g = GROUP_OF[h.tri]) n = norm(GROUPS[g].m.d(n));
      if (dot(n, d) > 0) n = -n;
      float F = .045f + .955f * powf(1 - sat(-dot(n, d)), 5);
      V3 m = norm(d - n * (2 * dot(n, d)));
      Hit q;
      V3 p = o + d * h.t + n * .01f;
      if (!S.trace<true>(p, m, q)) L += T * heaven(m) * F; else L += T * hazeColor(m) * (F * .25f);
      T = T * ((1 - F) * .90f);
      o = o + d * (h.t + .01f);
      continue;
    }
    Sf s; int g;
    look(h, o, d, s, g);
    if (!seen) { f.alb = s.alb + s.emi * .5f; f.nor = s.N; f.pos = s.P; f.dist = h.t; f.group = g; seen = true; }
    if (s.emi.x + s.emi.y + s.emi.z > 0) L += T * s.emi * (dep ? .7f : 1.f);
    V3 wo = -d, Pf = s.P + s.Ng * .006f, Pb = s.P - s.Ng * .006f;
    auto side = [&](V3 w) { return dot(w, s.Ng) > 0 ? Pf : Pb; };
    if (sunCol.x > 0) {
      V3 t, b; basis(sunDir, t, b);
      float a = 2 * PI * r.f(), q = .035f * sqrtf(r.f());
      V3 w = norm(sunDir + t * (cosf(a) * q) + b * (sinf(a) * q));
      if (dot(w, s.Ng) > 0 || s.trans > 0) { V3 e = evalF(s, wo, w); if (lum(e) > 1e-5f) L += T * e * sunCol * open(side(w), w, 1e30f); }
    }
    if (!LIGHTS.empty()) {
      float sum = 0, pick[64]; int n = min((int)LIGHTS.size(), 64);
      for (int i = 0; i < n; i++) { V3 v = LIGHTS[i].p - s.P; float q = dot(v, v) + LIGHTS[i].r * LIGHTS[i].r; float c = LIGHTS[i].out > -1 ? smooth(LIGHTS[i].out - .1f, LIGHTS[i].in, -dot(norm(v), LIGHTS[i].d)) + .002f : 1; pick[i] = lum(LIGHTS[i].c) / q * c; sum += pick[i]; }
      if (sum > 1e-6f) {
        float u = r.f() * sum; int i = 0;
        while (i < n - 1 && u > pick[i]) u -= pick[i++];
        const Light&l = LIGHTS[i];
        V3 q = l.p + norm(V3(r.f() - .5f, r.f() - .5f, r.f() - .5f)) * (l.r * cbrtf(r.f())), v = q - s.P;
        float t = len(v); V3 w = v * (1 / t);
        if (dot(w, s.Ng) > 0 || s.trans > 0) {
          float c = l.out > -1 ? smooth(l.out, l.in, -dot(w, l.d)) : 1;
          V3 e = evalF(s, wo, w);
          if (c > 0 && lum(e) > 1e-6f) L += T * e * l.c * (c / (t * t + l.r * l.r) * sum / pick[i] * open(side(w), w, max(.1f, t - l.r * 1.2f)));
        }
      }
    }
    float F = s.f0 + (1 - s.f0) * powf(1 - sat(dot(s.N, wo)), 5), ps = clampf(F * (s.rough < .3f ? 2.f : 1.f), .04f, .6f), a = max(s.rough * s.rough, .003f);
    if (r.f() < ps) {
      V3 t, b; basis(s.N, t, b);
      float u = r.f(), v = 2 * PI * r.f(), c = sqrtf((1 - u) / (1 + (a * a - 1) * u)), q = sqrtf(max(0.f, 1 - c * c));
      V3 hh = t * (q * cosf(v)) + b * (q * sinf(v)) + s.N * c;
      float oh = dot(wo, hh); V3 wi = hh * (2 * oh) - wo; float ni = dot(s.N, wi);
      if (ni <= 0 || dot(wi, s.Ng) <= 0 || oh <= 0) break;
      float nov = max(dot(s.N, wo), 1e-3f);
      T = T * min(4.f, F * g1(ni, a) * g1(nov, a) * oh / (nov * c) / ps); d = wi; o = Pf;
    } else {
      T = T * (s.amb / (1 - ps));
      V3 n = s.N; bool th = r.f() < s.trans;
      if (th) { n = -n; T = T * V3(1.15f, 1.1f, .75f); } else T = T * (1 - F);
      V3 t, b; basis(n, t, b);
      float u = r.f(), v = 2 * PI * r.f(), q = sqrtf(u);
      d = norm(t * (q * cosf(v)) + b * (q * sinf(v)) + n * sqrtf(max(0.f, 1 - u)));
      T = T * s.alb;
      if (!th && dot(d, s.Ng) <= 0) break;
      o = side(d);
    }
    if (dep++ > 0) { float p = min(.95f, max(T.x, max(T.y, T.z)) * 1.6f); if (r.f() > p) break; T = T * (1 / p); }
  }
  return isfinite(L.x + L.y + L.z) ? L : V3(0);
}

static Camera camera(const float*q) {
  Camera c; c.eye = V3(q[0], q[1], q[2]); c.fw = norm(V3(q[3], q[4], q[5]) - c.eye);
  V3 r = norm(cross(c.fw, V3(0, 0, 1))), u = cross(r, c.fw); float a = q[6] * PI / 180;
  c.rt = r * cosf(a) + u * sinf(a); c.up = u * cosf(a) - r * sinf(a); c.fov = tanf(q[7] * PI / 360);
  return c;
}
static bool onScreen(const Camera&c, V3 p, int W, int H, float&x, float&y) {
  V3 v = p - c.eye; float z = dot(v, c.fw);
  if (z < .5f) return false;
  x = (dot(v, c.rt) / z / (c.fov * W / H) + 1) * .5f * W; y = (1 - dot(v, c.up) / z / c.fov) * .5f * H;
  return true;
}

// Motion blur after the fact: along the fastest movement near a pixel, whatever is in front wins (after McGuire).
static void streak(vector<float>&c, const vector<float>&vel, const vector<float>&z, int W, int H) {
  const int K = 24;
  int tw = (W + K - 1) / K, th = (H + K - 1) / K;
  vector<float> top(tw * th * 2, 0.f), near2(tw * th * 2, 0.f);
  auto l2 = [](const float*v) { return v[0] * v[0] + v[1] * v[1]; };
  for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) { const float*v = &vel[((size_t)y * W + x) * 2]; float*t = &top[(y / K * tw + x / K) * 2]; if (l2(v) > l2(t)) { t[0] = v[0]; t[1] = v[1]; } }
  for (int y = 0; y < th; y++) for (int x = 0; x < tw; x++) for (int j = -1; j <= 1; j++) for (int i = -1; i <= 1; i++) { int a = x + i, b = y + j; if (a < 0 || b < 0 || a >= tw || b >= th) continue; float*t = &near2[(y * tw + x) * 2], *q = &top[(b * tw + a) * 2]; if (l2(q) > l2(t)) { t[0] = q[0]; t[1] = q[1]; } }
  vector<float> out(c.size());
#pragma omp parallel for schedule(dynamic, 8)
  for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
    size_t i = (size_t)y * W + x; const float*m = &near2[(y / K * tw + x / K) * 2]; float L = sqrtf(l2(m));
    if (L < .6f) { for (int k = 0; k < 3; k++) out[i * 3 + k] = c[i * 3 + k]; continue; }
    float vx = sqrtf(l2(&vel[i * 2])), w = 1 / max(.5f, vx), sum[3] = {c[i * 3] * w, c[i * 3 + 1] * w, c[i * 3 + 2] * w};
    const int N = 13; float jit = h3(x, y, 5) - .5f;
    for (int k = 0; k < N; k++) {
      if (k == N / 2) continue;
      float t = (k + jit + 1.f) / (N + 1.f) - .5f; int a = roundf(x + m[0] * t), b = roundf(y + m[1] * t);
      if (a < 0 || b < 0 || a >= W || b >= H) continue;
      size_t j = (size_t)b * W + a; float D = fabsf(t) * L, vy = sqrtf(l2(&vel[j * 2])), e = .06f * min(z[i], z[j]) + .5f;
      float f = sat(1 - (z[j] - z[i]) / e), g = sat(1 - (z[i] - z[j]) / e);
      auto cone = [&](float v) { return sat(1 - D / max(v * .5f, .01f)); };
      auto cyl = [&](float v) { return 1 - smooth(.95f * v * .5f, 1.05f * v * .5f + .01f, D); };
      float q = f * cone(vy) + g * cone(vx) + cyl(vy) * cyl(vx) * 2;
      w += q; for (int n = 0; n < 3; n++) sum[n] += c[j * 3 + n] * q;
    }
    for (int n = 0; n < 3; n++) out[i * 3 + n] = sum[n] / w;
  }
  c.swap(out);
}

static void soften(vector<float>&c, int W, int H, float s) {
  int R = ceilf(s * 2.5f); vector<float> k(R + 1), t(c.size()); float n = 0;
  for (int i = 0; i <= R; i++) { k[i] = expf(-i * i / (2 * s * s)); n += i ? 2 * k[i] : k[i]; }
  for (int pass = 0; pass < 2; pass++) {
#pragma omp parallel for schedule(static)
    for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) { float q[3] = {0, 0, 0}; for (int i = -R; i <= R; i++) { int a = pass ? x : min(max(x + i, 0), W - 1), b = pass ? min(max(y + i, 0), H - 1) : y; const float*v = &c[((size_t)b * W + a) * 3]; float w = k[abs(i)]; for (int n = 0; n < 3; n++) q[n] += v[n] * w; } for (int m = 0; m < 3; m++) t[((size_t)y * W + x) * 3 + m] = q[m] / n; }
    c.swap(t);
  }
}

static M34 matrix(const float*f) { M34 m; m.x = V3(f[0], f[4], f[8]); m.y = V3(f[1], f[5], f[9]); m.z = V3(f[2], f[6], f[10]); m.t = V3(f[3], f[7], f[11]); return m; }
static void need(void*p, size_t size, size_t n) { if (n && fread(p, size, n, stdin) != n) { fprintf(stderr, "frame ends too early\n"); exit(3); } }

int main() {
  int head[4]; need(head, 4, 4); int W = head[0], H = head[1], spp = head[2], frame = head[3];
  float q0[8], q1[8], lens[2], air[22]; need(q0, 4, 8); need(q1, 4, 8); need(lens, 4, 2); need(air, 4, 22);
  Camera cam = camera(q0), cam2 = camera(q1);
  auto v3 = [](const float*f) { return V3(f[0], f[1], f[2]); };
  sunDir = norm(v3(air)); sunCol = v3(air + 3); zenith = v3(air + 6); horizon = v3(air + 9); glowCol = v3(air + 12); groundCol = v3(air + 15);
  fogThick = air[18]; fogHigh = air[19]; fogFrom = air[20]; cloudy = air[21];
  float look2[4]; need(look2, 4, 4); float exposure = look2[0], bloom = look2[1], vignette = look2[2], fade = look2[3];
  int nl = rd<int>(); for (int i = 0; i < nl; i++) { float f[12]; need(f, 4, 12); LIGHTS.push_back({v3(f), v3(f + 3), norm(v3(f + 6)), f[9], f[10], f[11]}); }
  int np = rd<int>(); for (int i = 0; i < np; i++) { float f[9]; need(f, 4, 9); PUFFS.push_back({v3(f), v3(f + 5), f[3], f[4], f[8]}); }
  gz = 0; plane = false;
  int ng = rd<int>(); vector<int> group; vector<array<float, 18>> II; vector<Body> bodies; vector<int> bodyOf; vector<V3> world; vector<pair<int, int>> range;
  for (int g = 0; g < ng; g++) {
    float m[24]; need(m, 4, 24); Group q; q.m = matrix(m); q.i = q.m.inv(); q.m2 = matrix(m + 12); GROUPS.push_back(q);
    int nt = rd<int>(); vector<float> F((size_t)nt * 32); need(F.data(), 4, F.size());
    for (int i = 0; i < nt; i++) { const float*f = &F[(size_t)i * 32]; TriX x; for (int k = 0; k < 3; k++) { x.v[k] = v3(f + k * 3); x.n[k] = v3(f + 9 + k * 3); x.uv[k][0] = f[18 + k * 2]; x.uv[k][1] = f[19 + k * 2]; } x.col = v3(f + 24); x.mat = f[27]; x.seed = f[28]; x.p[0] = f[29]; x.p[1] = f[30]; x.p[2] = f[31]; addTri(x); GROUP_OF.push_back(g); }
    int ni = rd<int>(); vector<array<float, 18>> I(ni); need(I.data(), 72, ni); for (auto&f : I) { II.push_back(f); group.push_back(g); }
    int nb = rd<int>(); for (int i = 0; i < nb; i++) { Body b; float f[4]; need(f, 4, 4); b.k = f[0]; b.cell = f[1]; b.seed = f[2]; b.size = f[3]; int n = rd<int>(); vector<float> P((size_t)n * 13); need(P.data(), 4, P.size()); for (int j = 0; j < n; j++) { const float*p = &P[(size_t)j * 13]; Prim r; r.a = v3(p); r.ra = p[3]; r.b = v3(p + 4); r.rb = p[7]; r.col = v3(p + 8); r.mat = p[11]; r.fold = p[12]; b.p.push_back(r); } bodies.push_back(b); bodyOf.push_back(g); }
  }
  vector<vector<TriX>> skin(bodies.size());
#pragma omp parallel for schedule(dynamic, 1)
  for (size_t i = 0; i < bodies.size(); i++) bodies[i].mesh([&](V3 v[3], V3 n[3], const Prim&q) { TriX x; for (int k = 0; k < 3; k++) { x.v[k] = v[k]; x.n[k] = n[k]; x.uv[k][0] = v[k].x + v[k].y; x.uv[k][1] = v[k].z; } x.col = q.col; x.mat = q.mat; x.seed = bodies[i].seed; x.p[0] = x.p[1] = x.p[2] = 0; skin[i].push_back(x); });
  for (size_t i = 0; i < bodies.size(); i++) for (auto&x : skin[i]) { addTri(x); GROUP_OF.push_back(bodyOf[i]); }
  int ids[16][12]; memset(ids, -1, sizeof ids);
  for (size_t n = 0; n < II.size(); n++) { auto&f = II[n]; int k = f[0], v = (int)f[1] % KINDS[k].n; if (ids[k][v] < 0) ids[k][v] = S.add(KINDS[k].make(v)); M34 m; m.x = V3(f[2], f[5], f[8]); m.y = V3(f[3], f[6], f[9]); m.z = V3(f[4], f[7], f[10]); m.t = V3(f[11], f[12], f[13]); if (group[n]) { const M34&G = GROUPS[group[n]].m; m.t = G.p(m.t); m.x = G.d(m.x); m.y = G.d(m.y); m.z = G.d(m.z); } S.put(ids[k][v], m, f[17]); IX.push_back({V3(f[14], f[15], f[16]), f[17], KINDS[k].name == string("rubble") ? (int)CONCRETE : -1}); }
  { Mesh*m = new Mesh(); m->v.reserve(TR.size() * 3); for (size_t i = 0; i < TR.size(); i++) { const M34&G = GROUPS[GROUP_OF[i]].m; int a = m->vert(G.p(TR[i].v[0])), b = m->vert(G.p(TR[i].v[1])), c = m->vert(G.p(TR[i].v[2])); m->f.push_back({a, b, c}); } int id = S.add(m); M34 e; e.x = V3(1, 0, 0); e.y = V3(0, 1, 0); e.z = V3(0, 0, 1); e.t = V3(0); S.put(id, e); IX.push_back({V3(1), 0, -1}); solidInst = S.in.size() - 1; }
  S.finish();
  size_t n = (size_t)W * H; vector<float> A(n * 3), B(n * 3), g(n * 7), vel(n * 2, 0.f), zed(n, 1e5f);
  int m = ceilf(sqrtf((float)spp));
#pragma omp parallel for schedule(dynamic, 2)
  for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
    Rng r(((uint64_t)y << 32) | x, 97 + frame * 131); V3 c[2] = {V3(0), V3(0)}, al(0), no(0); float dz = 0; size_t i = (size_t)y * W + x; float best = 1e30f; First kept;
    for (int k = 0; k < m * m; k++) {
      float jx = (k % m + r.f()) / m, jy = (k / m + r.f()) / m, a = ((x + jx) / W * 2 - 1) * cam.fov * W / H, b = (1 - (y + jy) / H * 2) * cam.fov;
      V3 d = norm(cam.fw + cam.rt * a + cam.up * b), o = cam.eye;
      if (lens[0] > 0) { float t = lens[1] / dot(d, cam.fw), u = 2 * PI * r.f(), q = lens[0] * sqrtf(r.f()); V3 p = o + d * t; o += cam.rt * (cosf(u) * q) + cam.up * (sinf(u) * q); d = norm(p - o); }
      First f; V3 L = path(o, d, r, f); float l = lum(L); if (l > 7) L = L * (7 / l);
      c[k & 1] += L; al += f.alb; no += f.nor; dz += log2f(f.dist / 20 + 1); if (f.dist < best) { best = f.dist; kept = f; }
    }
    int h0 = (m * m + 1) / 2, h1 = m * m / 2; for (int k = 0; k < 3; k++) { A[i * 3 + k] = c[0][k] / h0; B[i * 3 + k] = c[1][k] / max(1, h1); g[i * 7 + k] = al[k] / (m * m); g[i * 7 + 3 + k] = no[k] / (m * m); }
    g[i * 7 + 6] = dz / (m * m) * .35f; zed[i] = kept.group < 0 ? 1e5f : best;
    // Where this point will be at the end of the exposure.
    V3 p = kept.group < 0 ? cam.eye + norm(cam.fw + cam.rt * (((x + .5f) / W * 2 - 1) * cam.fov * W / H) + cam.up * ((1 - (y + .5f) / H * 2) * cam.fov)) * 1e5f : kept.pos, p2 = p;
    if (kept.group > 0) p2 = GROUPS[kept.group].m2.p(GROUPS[kept.group].i.p(p));
    float x0, y0, x1, y1; if (onScreen(cam, p, W, H, x0, y0) && onScreen(cam2, p2, W, H, x1, y1)) { float vx = x1 - x0, vy = y1 - y0, l = sqrtf(vx * vx + vy * vy), top = W * .06f; if (l > top) { vx *= top / l; vy *= top / l; } vel[i * 2] = vx; vel[i * 2 + 1] = vy; }
  }
  vector<float> pic; nlm(A, B, 3, W, H, g, pic, 4);
  streak(pic, vel, zed, W, H);
  if (bloom > 0) for (float s : {W * .008f, W * .035f}) { vector<float> hi(pic.size()); for (size_t i = 0; i < n; i++) { float l = max(pic[i * 3], max(pic[i * 3 + 1], pic[i * 3 + 2])), k = l > .95f ? (l - .95f) / l : 0; for (int c = 0; c < 3; c++) hi[i * 3 + c] = pic[i * 3 + c] * k; } soften(hi, W, H, s); for (size_t i = 0; i < pic.size(); i++) pic[i] += hi[i] * bloom; }
  vector<uint8_t> out(n * 3);
  for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
    size_t i = (size_t)y * W + x; float a = (x + .5f) / W * 2 - 1, b = (y + .5f) / H * 2 - 1, v = (1 - vignette * smooth(.35f, 1.55f, a * a * .8f + b * b * .75f)) * exposure * fade;
    V3 c(pic[i * 3] * v, pic[i * 3 + 1] * v, pic[i * 3 + 2] * v); float l = lum(c);
    c = V3(l) + (c - V3(l)) * .92f; float t = sat(l * 1.6f); c = c * mix(V3(.94f, 1.0f, 1.08f), V3(1.045f, 1.0f, .94f), t);
    float gr = (h3(x, y, frame * 7 + 3) + h3(x, y, frame * 7 + 4) - 1) * .014f;
    for (int k = 0; k < 3; k++) { float e = srgb(c[k]); e = e + (e * e * (3 - 2 * e) - e) * .28f + gr * fade; out[i * 3 + k] = (uint8_t)clampf(e * 255 + .5f, 0, 255); }
  }
  fwrite(out.data(), 1, out.size(), stdout);
  return 0;
}
