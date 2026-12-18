# Kabuk iki kisilik mod: ayri Realtime Database olusturur, kurallarini yukler, kurallari dener.
# Yalnizca kendi veritabanina dokunur; Firestore ve diger oyunlar degismez.
import json, os, re, sys, time, requests
from google.oauth2 import service_account
from google.auth.transport.requests import Request
PROJE, DB, YER = 'scribble-kick', 'scribble-kick-kabuk', 'europe-west1'
URL = f'https://{DB}.{YER}.firebasedatabase.app'
cr = service_account.Credentials.from_service_account_file(os.environ['ANAHTAR'], scopes=[
    'https://www.googleapis.com/auth/cloud-platform', 'https://www.googleapis.com/auth/firebase.database', 'https://www.googleapis.com/auth/userinfo.email'])
cr.refresh(Request()); H = {'Authorization': 'Bearer ' + cr.token}
def kisalt(r): return r.status_code, r.text[:400].replace('\n', ' ')
API = f'https://firebasedatabase.googleapis.com/v1beta/projects/{PROJE}/locations'
r = requests.get(f'{API}/-/instances', headers=H); print('mevcut veritabanlari', kisalt(r))
if r.status_code == 403 and 'has not been used' in r.text or 'SERVICE_DISABLED' in r.text:
    e = requests.post(f'https://serviceusage.googleapis.com/v1/projects/{PROJE}/services/firebasedatabase.googleapis.com:enable', headers=H); print('servis acma', kisalt(e)); time.sleep(60)
    r = requests.get(f'{API}/-/instances', headers=H); print('mevcut veritabanlari', kisalt(r))
var = any(i['name'].endswith('/' + DB) for i in r.json().get('instances', [])) if r.ok else False
if not var:
    r = requests.post(f'{API}/{YER}/instances', params={'databaseId': DB}, headers=H, json={'type': 'USER_DATABASE'}); print('olusturma', kisalt(r))
    if not r.ok and r.status_code != 409: sys.exit(1)
    time.sleep(15)
for k in range(6):
    r = requests.put(f'{URL}/.settings/rules.json', headers=H, data=open('kabuk/kurallar.json', 'rb').read()); print('kurallar', kisalt(r))
    if r.ok: break
    time.sleep(10)
else: sys.exit(1)
# deneme: iki gecici anonim oyuncu
key = re.search(r'apiKey:\s*"([^"]+)"', open('amiral-batti/' + next(f for f in os.listdir('amiral-batti') if f.endswith(('.html', '.js')) and 'apiKey' in open('amiral-batti/' + f, encoding='utf8', errors='ignore').read()), encoding='utf8').read()).group(1)
ID = 'https://identitytoolkit.googleapis.com/v1/accounts'
def gir(ref):
    r = requests.post(f'{ID}:signUp', params={'key': key}, json={'returnSecureToken': True}, headers={'Referer': ref, 'Origin': ref.rstrip('/')}); print('anonim giris', r.status_code, '' if r.ok else r.text[:300]); r.raise_for_status(); return r.json()
a, b = gir('https://oyun.kabuk.local/'), gir('https://oyun.kabuk.local/')
D = {'s': 1, 'n': 'Deneme', 'w': 3, 'p': [1.5, 2, 3, 0.1], 'v': [0, 0, 0], 'm': 'yuru', 'g': 1, 'f': 0, 'h': [1, 2, 3, 1], 'r': -1, 'b': 0, 'c': ['pijama', 'fes', '', '', ''], 'y': {'3': 5}, 'e': [1, 5, 1], 'z': 0, 'q': 123}
ok = True
def dene(ad, beklenen, r):
    global ok; s = r.status_code == beklenen; ok &= s; print('TAMAM ' if s else 'HATA  ', ad, r.status_code, '' if s else r.text[:200])
U = lambda oda, kim=None: f'{URL}/kabuk/{oda}' + (f'/{kim}' if kim else '') + '.json'
A, B = {'auth': a['idToken']}, {'auth': b['idToken']}; ua, ub = a['localId'], b['localId']
dene('kendi yerine yazar', 200, requests.put(U('test', ua), params=A, json=D))
dene('bos degerlerle yazar', 200, requests.put(U('test', ua), params=A, json={**D, 'e': None, 'y': {}, 'h': 0}))
r = requests.get(U('test'), params=B); dene('odayi arkadasi okur', 200, r); print('   okunan', ua in (r.json() or {}))
dene('baskasinin yerine yazamaz', 401, requests.put(U('test', ub), params=A, json=D))
dene('girissiz okuyamaz', 401, requests.get(U('test')))
dene('tum odalari okuyamaz', 401, requests.get(f'{URL}/kabuk.json', params=A))
dene('fazla alan yazamaz', 401, requests.put(U('test', ua), params=A, json={**D, 'x': 'cop'}))
dene('uzun ad yazamaz', 401, requests.put(U('test', ua), params=A, json={**D, 'n': 'a' * 13}))
dene('gecersiz oda kodu', 401, requests.put(U('uzunkod', ua), params=A, json=D))
dene('ayrilinca siler', 200, requests.delete(U('test', ua), params=A))
for u in (a, b): requests.post(f'{ID}:delete', params={'key': key}, json={'idToken': u['idToken']})
print('ADRES', URL); sys.exit(0 if ok else 1)
