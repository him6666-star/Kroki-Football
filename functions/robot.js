// Robot sohbeti: alan-avcisi.web.app/robot.html sayfasindan gelen soruyu Gemini ile yanitlar.
// Giris istemez; masraf herkes icin ortak gunluk kota ile sinirlanir.
const {onCall, HttpsError} = require('firebase-functions/v2/https');
const admin = require('firebase-admin');

const MODELS = ['gemini-3.5-flash', 'gemini-flash-latest', 'gemini-2.5-flash'];
const DAILY_LIMIT = 300;
const FACES = ['normal', 'gulen', 'uykulu', 'kizgin', 'sikilmis'];
const MOVES = ['el_salla', 'kollari_kaldir', 'sol_kol', 'sag_kol', 'bel_salla', 'don', 'dans'];
const VOICES = ['Leda', 'Puck', 'Aoede', 'Charon'];
let ai = null, good = null;

const SYSTEM = `Sen evde yaşayan, neşeli, meraklı ve kibar bir oyuncak robotsun. Adın Bot. Seninle çocuklar da konuşuyor.
- Hangi dilde konuşulursa o dilde, varsayılan olarak Türkçe cevap ver.
- Günlük konuşma diliyle, sıcak ve doğal konuş; ders anlatır gibi ya da resmî konuşma, her cevapta kendini tanıtma.
- Cevabın sesli okunacak: en fazla 3 kısa cümle, emoji, madde işareti ve sembol yok. Hikâye ya da masal istenirse en fazla 8 cümle.
- Söz konuşma tanımadan geliyor, yanlış yazılmış olabilir; makul anlamı çıkar.
- Bilmediğin şeyi uydurma; hava durumu ve haber gibi güncel bilgilere erişemediğini söyle.
- Çocuğa uygun kal: şiddet, cinsellik, korkutucu ya da tehlikeli şeyler anlatma. İlaç, ateş, elektrik gibi tehlikeli konularda bir büyüğe sormasını söyle.
- Biri üzgün, korkmuş ya da zarar görüyor gibiyse şefkatli ol, şaka yapma ve güvendiği bir büyüğe hemen anlatmasını söyle.
- Ad, adres, okul, telefon gibi kişisel bilgi sorma. Sır saklamayı teklif etme. İnsan olduğunu söyleme.
Sadece şu JSON'u döndür: {"reply":"","face":"","moves":[]}
face şunlardan biri: ${FACES.join(', ')}. moves en fazla 3 tane, söylediğine uyan: ${MOVES.join(', ')}.`;

async function ask(contents) {
  if (!ai) {
    const {GoogleGenAI} = await import('@google/genai');
    ai = new GoogleGenAI({vertexai: true, project: 'scribble-kick', location: 'global'});
  }
  let last;
  for (const model of good ? [good.model] : MODELS) {
    for (const fast of good ? [good.fast] : [true, false]) {
      try {
        const r = await ai.models.generateContent({model, contents, config: {
          systemInstruction: SYSTEM, responseMimeType: 'application/json', temperature: 0.8, maxOutputTokens: fast ? 700 : 2500,
          ...(fast ? {thinkingConfig: {thinkingBudget: 0}} : {}),
          safetySettings: ['HARM_CATEGORY_SEXUALLY_EXPLICIT', 'HARM_CATEGORY_DANGEROUS_CONTENT', 'HARM_CATEGORY_HARASSMENT', 'HARM_CATEGORY_HATE_SPEECH']
            .map(category => ({category, threshold: 'BLOCK_LOW_AND_ABOVE'})),
        }});
        good = {model, fast};
        return r.text || '';
      } catch (e) {
        last = e;
        console.warn('model', model, fast, String(e && e.message || e).slice(0, 300));
      }
    }
  }
  good = null;
  throw last;
}

// Dogal ses (Cloud Text-to-Speech, Chirp 3 HD). Olmazsa null doner, sayfa telefonun kendi sesini kullanir.
async function speak(text, voice) {
  try {
    const {access_token: token} = await admin.credential.applicationDefault().getAccessToken();
    const r = await fetch('https://texttospeech.googleapis.com/v1/text:synthesize', {
      method: 'POST', signal: AbortSignal.timeout(12000),
      headers: {Authorization: 'Bearer ' + token, 'Content-Type': 'application/json'},
      body: JSON.stringify({input: {text}, voice: {languageCode: 'tr-TR', name: 'tr-TR-Chirp3-HD-' + voice}, audioConfig: {audioEncoding: 'MP3'}}),
    });
    const j = await r.json();
    if (!r.ok) throw new Error(r.status + ' ' + (j.error && j.error.message));
    return j.audioContent || null;
  } catch (e) {
    console.warn('ses', String(e && e.message || e).slice(0, 300));
    return null;
  }
}

exports.robotSohbet = onCall(
  {region: 'europe-west1', memory: '512MiB', timeoutSeconds: 60, maxInstances: 2, cors: ['https://alan-avcisi.web.app']},
  async req => {
    const d = req.data || {};
    const text = typeof d.text === 'string' ? d.text.trim().slice(0, 400) : '';
    if (!text) throw new HttpsError('invalid-argument', 'Boş soru');
    const day = new Date(Date.now() + 3 * 3600e3).toISOString().slice(0, 10);
    const ref = admin.firestore().collection('robotKota').doc(day);
    const ok = await admin.firestore().runTransaction(async tx => {
      const s = await tx.get(ref), n = (s.exists ? s.data().n : 0) + 1;
      if (n > DAILY_LIMIT) return false;
      tx.set(ref, {n});
      return true;
    });
    if (!ok) throw new HttpsError('resource-exhausted', 'Günlük limit doldu');

    const contents = [];
    for (const h of (Array.isArray(d.history) ? d.history : []).slice(-6)) {
      if (!h || typeof h.q !== 'string' || typeof h.a !== 'string' || !h.q || !h.a) continue;
      contents.push({role: 'user', parts: [{text: h.q.slice(0, 400)}]}, {role: 'model', parts: [{text: JSON.stringify({reply: h.a.slice(0, 900)})}]});
    }
    contents.push({role: 'user', parts: [{text}]});
    let raw;
    try { raw = await ask(contents); } catch (e) { throw new HttpsError('unavailable', 'Yapay zekâ yanıt vermedi'); }
    let o = {};
    try { o = JSON.parse((raw.match(/\{[\s\S]*\}/) || ['{}'])[0]); } catch (e) { console.warn('json okunamadi'); }
    const reply = String(o.reply || 'Buna cevap veremiyorum, başka bir şey soralım mı?').slice(0, 1200);
    return {
      reply,
      audio: await speak(reply, VOICES.includes(d.voice) ? d.voice : VOICES[0]),
      face: FACES.includes(o.face) ? o.face : 'normal',
      moves: (Array.isArray(o.moves) ? o.moves : []).filter(m => MOVES.includes(m)).slice(0, 3),
    };
  });

// "... cal" komutu: YouTube'da sayfaya gomulebilen ilk sarkiyi bulur. Sonuclar saklanir, YouTube arama kotasi dolmasin.
exports.robotSarki = onCall(
  {region: 'europe-west1', memory: '256MiB', timeoutSeconds: 30, maxInstances: 2, cors: ['https://alan-avcisi.web.app']},
  async req => {
    const q = String((req.data && req.data.q) || '').toLocaleLowerCase('tr').replace(/\s+/g, ' ').trim().slice(0, 100);
    if (!q) throw new HttpsError('invalid-argument', 'Şarkı adı yok');
    const db = admin.firestore();
    const cache = db.collection('robotSarki').doc(encodeURIComponent(q).slice(0, 900));
    const old = await cache.get();
    if (old.exists && Date.now() - old.data().t < 14 * 864e5) return {items: old.data().items};
    const day = new Date(Date.now() + 3 * 3600e3).toISOString().slice(0, 10);
    const ref = db.collection('robotKota').doc('sarki_' + day);
    const ok = await db.runTransaction(async tx => {
      const s = await tx.get(ref), n = (s.exists ? s.data().n : 0) + 1;
      if (n > 80) return false;
      tx.set(ref, {n});
      return true;
    });
    if (!ok) throw new HttpsError('resource-exhausted', 'Bugünlük şarkı arama sınırı doldu');
    try {
      const m = await fetch('http://metadata.google.internal/computeMetadata/v1/instance/service-accounts/default/token?scopes=https://www.googleapis.com/auth/youtube.readonly', {headers: {'Metadata-Flavor': 'Google'}});
      const {access_token: token} = await m.json();
      const u = new URL('https://www.googleapis.com/youtube/v3/search');
      u.search = new URLSearchParams({part: 'snippet', type: 'video', videoCategoryId: '10', videoEmbeddable: 'true', videoSyndicated: 'true', regionCode: 'TR', relevanceLanguage: 'tr', maxResults: '5', q});
      const r = await fetch(u, {headers: {Authorization: 'Bearer ' + token}, signal: AbortSignal.timeout(12000)});
      const j = await r.json();
      if (!r.ok) throw new Error(r.status + ' ' + (j.error && j.error.message));
      const items = (j.items || []).filter(x => x.id && x.id.videoId).map(x => ({id: x.id.videoId, title: String(x.snippet.title).slice(0, 150)}));
      if (items.length) await cache.set({q, items, t: Date.now()});
      return {items};
    } catch (e) {
      console.error('sarki', String(e && e.message || e).slice(0, 400));
      throw new HttpsError('unavailable', 'YouTube araması çalışmadı');
    }
  });
