# Kabuk: Play durumunu gosterir; play.txt "evet" ise AAB'yi kapali teste (alpha) taslak olarak yukler.
import json, os, sys
from google.oauth2 import service_account
from googleapiclient.discovery import build
from googleapiclient.http import MediaFileUpload
from googleapiclient.errors import HttpError
P = 'com.fairridegames.kabuk'
c = service_account.Credentials.from_service_account_info(json.loads(os.environ['PLAY_JSON']), scopes=['https://www.googleapis.com/auth/androidpublisher'])
s = build('androidpublisher', 'v3', credentials=c, cache_discovery=False)
try: e = s.edits().insert(packageName=P, body={}).execute()['id']
except HttpError as x: print('PLAY: uygulama yok ya da erisim izni yok, HTTP', x.status_code, x.reason); sys.exit(0)
for t in s.edits().tracks().list(packageName=P, editId=e).execute().get('tracks', []):
    print('PLAY kanal', t['track'], [(r.get('name'), r.get('status'), r.get('versionCodes')) for r in t.get('releases', [])])
if open('play.txt').read().strip() != 'evet': print('PLAY: yukleme kapali (play.txt)'); sys.exit(0)
b = s.edits().bundles().upload(packageName=P, editId=e, media_body=MediaFileUpload(sys.argv[1], mimetype='application/octet-stream', resumable=True)).execute()
n = [{'language': f[9:], 'text': open('whatsnew/' + f, encoding='utf8').read().strip()} for f in os.listdir('whatsnew')]
s.edits().tracks().update(packageName=P, editId=e, track='alpha', body={'track': 'alpha', 'releases': [{'name': os.environ['SURUM_ADI'], 'versionCodes': [str(b['versionCode'])], 'status': 'draft', 'releaseNotes': n}]}).execute()
s.edits().commit(packageName=P, editId=e).execute()
print('PLAY: kapali teste taslak yuklendi, surum kodu', b['versionCode'])
