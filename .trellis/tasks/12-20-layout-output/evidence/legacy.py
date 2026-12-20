"""Compare four unchanged resume layouts using two compiled revisions in one Chromium."""
import json,sys,os,mimetypes,io
from pathlib import Path
from urllib.parse import urlsplit
from playwright.sync_api import sync_playwright
from PIL import Image,ImageChops
root=Path(__file__).resolve().parent
resume=json.loads((root.parent.parent/'12-20-template-layout-parity/evidence/fixture.json').read_text(encoding='utf8'))
def render(browser,dist,key):
    page=browser.new_page(locale='zh-CN',viewport={'width':1440,'height':1000})
    def asset(route):
        f=dist/urlsplit(route.request.url).path.lstrip('/')
        route.fulfill(body=f.read_bytes(),content_type='application/javascript' if f.suffix=='.js' else mimetypes.guess_type(str(f))[0])
    page.route('**/*',asset)
    page.goto('http://localhost:4290/export.html')
    page.evaluate('v=>window.smartResumeExportRender(v)',{'resume':dict(resume,templateKey=key),'language':'zh-CN'})
    page.evaluate('document.fonts.ready')
    pages=page.locator('.resume-preview-paper--page')
    frames=[Image.open(io.BytesIO(p.screenshot())).convert('RGB') for p in pages.all()]
    page.close()
    return frames
with sync_playwright() as p:
    b=p.chromium.launch(executable_path=str(next((Path(os.environ['LOCALAPPDATA'])/'ms-playwright/chromium_headless_shell-1223').rglob('chrome-headless-shell.exe'))))
    report={}
    for key in ['grid-slate','ink-flow','north-star','pure-form']:
        before,after=[render(b,Path(dist),key) for dist in sys.argv[1:3]]
        report[key]={'baseline_pages':len(before),'current_pages':len(after),'changed_bounds':[ImageChops.difference(a,c).getbbox() for a,c in zip(before,after)]}
    (root/'legacy.json').write_text(json.dumps(report,indent=2),encoding='utf8')
    print(report)
    b.close()
