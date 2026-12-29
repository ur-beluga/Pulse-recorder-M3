# Runs during the GitHub build: packs the web fonts into the app
import pathlib, re, urllib.request

assets = pathlib.Path('app/src/main/assets')
page = assets / 'index.html'
html = page.read_text(encoding='utf-8')
link = re.search(r'<link href="(https://fonts\.googleapis\.com/css2[^"]+)" rel="stylesheet" />', html)

def get(url):
    agent = {'User-Agent': 'Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 Chrome/130.0 Safari/537.36'}
    return urllib.request.urlopen(urllib.request.Request(url, headers=agent), timeout=60).read()

css = get(link.group(1)).decode()
(assets / 'fonts').mkdir(exist_ok=True)
for i, url in enumerate(sorted(set(re.findall(r'url\((https://[^)]+)\)', css)))):
    (assets / 'fonts' / f'{i}.woff2').write_bytes(get(url))
    css = css.replace(f'url({url})', f'url(fonts/{i}.woff2)')
(assets / 'fonts.css').write_text(css)
page.write_text(html.replace(link.group(0), '<link href="fonts.css" rel="stylesheet" />'), encoding='utf-8')
