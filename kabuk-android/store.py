# Kabuk magaza sayfasi: metinler, ikon, one cikan gorsel, telefon goruntuleri, iletisim adresi. magaza.txt "evet" ise calisir.
import glob, json, os, sys
from google.oauth2 import service_account
from googleapiclient.discovery import build
from googleapiclient.http import MediaFileUpload
from googleapiclient.errors import HttpError
P, L, D = 'com.fairridegames.kabuk', 'tr-TR', 'store/tr-TR/'
if open('magaza.txt').read().strip() != 'evet': print('MAGAZA: kapali (magaza.txt)'); sys.exit(0)
c = service_account.Credentials.from_service_account_info(json.loads(os.environ['PLAY_JSON']), scopes=['https://www.googleapis.com/auth/androidpublisher'])
s = build('androidpublisher', 'v3', credentials=c, cache_discovery=False).edits()
e = s.insert(packageName=P, body={}).execute()['id']; k = dict(packageName=P, editId=e)
s.details().update(**k, body={'defaultLanguage': L, 'contactEmail': 'him6666@gmail.com'}).execute()
s.listings().update(**k, language=L, body={**json.load(open(D + 'listing.json', encoding='utf8')), 'language': L}).execute()
for t, fs in (('icon', ['store/icon-512.png']), ('featureGraphic', [D + 'feature.png']), ('phoneScreenshots', sorted(glob.glob(D + 'phone-*.png')))):
    s.images().deleteall(**k, language=L, imageType=t).execute()
    for f in fs: s.images().upload(**k, language=L, imageType=t, media_body=MediaFileUpload(f, mimetype='image/png')).execute()
    print('MAGAZA', t, len(fs))
try: s.commit(**k).execute()
except HttpError as x:
    if 'changesNotSentForReview' not in str(x): raise
    s.commit(**k, changesNotSentForReview=True).execute()
print('MAGAZA: tamam')
