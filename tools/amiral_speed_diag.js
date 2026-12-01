// Amiral Batti: gercek oyuncularin online maclarinda sira gecikmelerini olcer (ab_logs) + veritabani konumu
const admin = require('firebase-admin');
admin.initializeApp({ credential: admin.credential.applicationDefault(), projectId: 'scribble-kick' });
const db = admin.firestore();
const ms = s => { const [h, m, x] = s.split(':'); return ((+h * 60 + +m) * 60 + parseFloat(x)) * 1000; };
const med = a => { if (!a.length) return '-'; const b = [...a].sort((x, y) => x - y); return Math.round(b[b.length >> 1]); };
(async () => {
  try {
    const tok = await admin.credential.applicationDefault().getAccessToken();
    const r = await fetch('https://firestore.googleapis.com/v1/projects/scribble-kick/databases/(default)', { headers: { Authorization: 'Bearer ' + tok.access_token } });
    const j = await r.json(); console.log('DB konum:', j.locationId, j.type);
  } catch (e) { console.log('konum alinamadi', e.message); }
  const qs = await db.collection('ab_logs').orderBy('t', 'desc').limit(12).get();
  for (const d of qs.docs) {
    const x = d.data(); if (/Headless/.test(x.ua || '')) continue;
    const L = (x.log || []).map(l => ({ t: ms(l.slice(0, 12)), s: l.slice(13) }));
    const ack = [], res = [], pendSeen = [], snapGap = [];
    let lastAtes = null, lastN = null, lastSnap = null;
    for (const e of L) {
      let m;
      if ((m = e.s.match(/^ateş #(\d+)/))) { lastAtes = e.t; lastN = +m[1]; }
      else if ((m = e.s.match(/^atış gitti #(\d+)/)) && lastAtes) ack.push(e.t - lastAtes);
      else if ((m = e.s.match(/^snap v\d+ \S+ .* res=(\d+) (srv|cache)/))) {
        if (lastAtes != null && +m[1] === lastN + 1) { res.push(e.t - lastAtes); lastAtes = null; }
        if (lastSnap) snapGap.push(e.t - lastSnap); lastSnap = e.t;
      }
    }
    const when = x.t ? x.t.toDate().toISOString().slice(0, 16) : '?';
    console.log(`${when} ${d.id.slice(0, 10)} ${(x.ua || '').replace(/Mozilla\/5.0 /, '').slice(0, 70)}`);
    if (res.length && med(res) > 2000) { console.log('   --- YAVAS MAC LOGU ---'); for (const l of (x.log || []).slice(-140)) console.log('   |', l); }
    console.log(`   atis yazma onayi med ${med(ack)}ms (n=${ack.length}) | sonucu gorme med ${med(res)}ms max ${res.length ? Math.max(...res) : '-'} (n=${res.length}) | cache snap: ${L.filter(e => / cache$/.test(e.s)).length}`);
  }
})().catch(e => { console.error(e); process.exit(1); });
