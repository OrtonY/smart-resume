"""Run against an isolated test-profile backend on 127.0.0.1:8080 with the built frontend in classpath:static."""
import json, os, re, secrets, urllib.request, urllib.error, sys
from pathlib import Path
from playwright.sync_api import sync_playwright
root=Path(__file__).resolve().parent
base='http://localhost:8080'
data=json.loads((root.parent.parent/'12-20-template-layout-parity/evidence/fixture.json').read_text(encoding='utf-8'))
headers={'Content-Type':'application/json','Accept-Language':'zh-CN','X-Resume-Language':'zh-CN'}
def api(path, body=None, method=None, binary=False):
    req=urllib.request.Request(base.replace('localhost','127.0.0.1')+'/api'+path,headers=headers,data=None if body is None else json.dumps(body).encode(), method=method)
    try:
        with urllib.request.urlopen(req,timeout=60) as res:
            raw=res.read()
            if binary: return raw
            return json.loads(raw)['data']
    except urllib.error.HTTPError as ex:
        raise RuntimeError(f'{path}: {ex.code} {ex.read().decode()[:160]}') from ex
token=api('/system/register',dict(username='layout'+secrets.token_hex(4),password=secrets.token_urlsafe(18)))['accessToken']
headers['X-Access-Token']=token
catalog=api('/templates')
print([t['key'] for t in catalog],flush=True)
with sync_playwright() as p:
    b=p.chromium.launch(executable_path=str(next((Path(os.environ['LOCALAPPDATA'])/'ms-playwright/chromium_headless_shell-1223').rglob('chrome-headless-shell.exe'))))
    page=b.new_page(viewport=dict(width=1440,height=1000),locale='zh-CN')
    page.add_init_script('localStorage.setItem("smart-resume-access-token",'+json.dumps(token)+')')
    page.route('**/app/resumes/*',lambda r:r.fulfill(body=urllib.request.urlopen('http://127.0.0.1:8080/index.html').read(),content_type='text/html'))
    page.route('**/share/layout-*',lambda r:r.fulfill(body=urllib.request.urlopen('http://127.0.0.1:8080/index.html').read(),content_type='text/html'))
    for key in filter(None,os.environ.get('LAYOUT_TEMPLATES','grid-slate,date-rail,project-case,pure-form,north-star,ink-flow').split(',')):
        content=data['content'].copy()
        if key=='project-case': content['projectExperience']=[dict(name='案例集',role='负责人',startDate='2020',endDate='2021',description='交付多区域容灾演练。')]
        detail=api('/resumes',dict(title='跨页校样',templateKey=key));id=detail['id']
        layout=dict(data['layout'])
        if key=='date-rail': layout['workExperience']={'bodyGap':6,'entryGap':16}
        req=dict(title='跨页校样',templateKey=key,layout=layout,content=content)
        saved=api('/resumes/'+id,req,'PUT')
        page.goto(base+'/app/resumes/'+id)
        cards=page.locator('.resume-editor-preview .resume-preview-paper--page')
        cards.first.wait_for()
        page.evaluate('document.fonts.ready')
        if key=='date-rail':
            cards.first.screenshot(path=root/'date-rail-default.png')
            for fmt in ['docx','pdf']:
                (root/f'edge-rail-default.{fmt}').write_bytes(api('/resumes/'+id+'/exports/'+fmt,binary=True))
            cards.first.locator('.resume-template__entry-meta').first.click()
            ctl=page.locator('.work-layout-controls')
            ctl.locator('select').last.select_option('below')
            ctl.locator('input').first.fill('10')
            ctl.locator('input').last.fill('24')
            page.wait_for_function("document.querySelector('.resume-preview-modal [data-work-layout=below]') !== null")
            page.screenshot(path=root/'date-selected.png')
            import time
            for attempt in range(30):
                rules=api('/resumes/'+id)['layout'].get('workExperience',{})
                if rules==dict(datePosition='below',bodyGap=10,entryGap=24): break
                time.sleep(.2)
            assert rules==dict(datePosition='below',bodyGap=10,entryGap=24),rules
            ctl.get_by_role('button',name='重置本模块').click()
            assert ctl.locator('select').last.input_value()==''
            ctl.locator('select').last.select_option('right')
            page.locator('.resume-preview-modal [data-work-layout=right]').first.wait_for(state='attached')
            ctl.locator('select').last.select_option('below')
            ctl.locator('input').first.fill('10')
            ctl.locator('input').last.fill('24')
            page.wait_for_timeout(1400)
            page.reload()
            cards.first.locator('[data-work-layout=below]').first.wait_for()
        if key=='date-rail':
            snapshot=api('/resumes/'+id+'/versions',{},'POST')
            version=api('/resumes/'+id+'/versions/'+str(snapshot['id']))
            assert version['snapshot']['layout']['workExperience']==rules
            # Test switching with persisted content and restoring the original template.
            for template in ['pure-form',key]:
                state=api('/resumes/'+id)
                request={field:state[field] for field in ['title','content','layout']}
                api('/resumes/'+id,{**request,'templateKey':template},'PUT')
                assert api('/resumes/'+id)['layout']['workExperience']==rules
        if key=='date-rail':
            page.set_viewport_size({'width':390,'height':844})
            page.locator('.resume-editor-mobile-tabs label').filter(has_text='预览').click()
            page.locator('.resume-editor-preview .resume-preview-stage--interactive').focus()
            page.keyboard.press('Enter')
            page.get_by_role('button',name='模块排版').click()
            controls=page.locator('.work-layout-controls')
            controls.locator('select').last.focus()
            page.keyboard.press('ArrowUp')
            page.keyboard.press('Enter')
            controls.locator('select').last.select_option('below')
            page.screenshot(path=root/'mobile-layout.png')
            page.set_viewport_size({'width':1440,'height':1000})
            page.reload()
            cards.first.wait_for()
        if key=='project-case':
            for fmt in ['PDF','Word','JSON']:
                page.locator('.resume-editor-shell__actions--desktop .ant-dropdown-trigger').filter(has=page.locator('.anticon-download')).click()
                label = re.compile('Word|DOCX', re.I) if fmt == 'Word' else fmt
                item = page.get_by_role('menuitem').filter(has_text=label)
                with page.expect_download() as download:item.click()
                file=download.value
                if fmt=='JSON':
                    file.save_as(root/'visible-content.json')
                    exported=json.loads((root/'visible-content.json').read_text(encoding='utf8'))
                    assert exported['workExperience']==content['workExperience'] and 'layout' not in exported
        if key=='date-rail':
            path='/resumes/'+id
            state=api(path)
            changed={field:state[field] for field in ['title','content','layout','templateKey']}
            changed['layout']={**changed['layout'],'workExperience':{'datePosition':'right','bodyGap':0}}
            api(path,changed,'PUT')
            restored=api(path+'/versions/'+snapshot['id']+'/restore',{},'POST')
            assert restored['layout']['workExperience']==rules
            copied=api(path+'/copy',{'title':'布局副本'},'POST')
            assert copied['layout']['workExperience']==rules
        share=api('/resumes/'+id+'/shares',dict(title='测试',mode='LATEST'))
        for fmt in ['pdf','docx']:
            raw=api('/resumes/'+id+'/exports/'+fmt,binary=True)
            path=root/f'{key}.{fmt}'
            path.write_bytes(raw)
            shared=api('/public/shares/'+share['shareCode']+'/export/'+fmt,binary=True)
            assert shared[:4]==raw[:4]
        # Render public route with real APIs at full page width for comparison.
        url=base+share['sharePath']
        page.route(url,lambda r:r.fulfill(body=urllib.request.urlopen('http://127.0.0.1:8080/index.html').read(),content_type='text/html'))
        page.goto(url)
        pages=page.locator('.resume-preview-pages').first.locator('.resume-preview-paper--page')
        pages.first.wait_for()
        page.evaluate('document.fonts.ready')
        for i in range(pages.count()):
            pages.nth(i).screenshot(path=root/f'{key}-preview-{i+1}.png')
        if key=='grid-slate':
            with page.expect_response(lambda r:'/export/pdf' in r.url and r.status==200) as result:
                page.get_by_role('button',name='查看最终 PDF').click()
            link=page.get_by_role('link',name='下载此 PDF')
            link.wait_for()
            url=link.get_attribute('href')
            assert url==page.locator('iframe[src^="blob:"]').first.get_attribute('src')
            proof_hash=page.evaluate("""async url=>Array.from(new Uint8Array(await crypto.subtle.digest('SHA-256',await (await fetch(url)).arrayBuffer()))).map(v=>v.toString(16).padStart(2,'0')).join('')""",url)
            with page.expect_download() as dl: page.get_by_role('link',name='下载此 PDF').click()
            copied=Path(dl.value.path()).read_bytes()
            import hashlib
            assert hashlib.sha256(copied).hexdigest()==proof_hash
            page.keyboard.press('Escape')
        pdf_url='**/api/public/shares/*/export/pdf'
        page.route(pdf_url,lambda r:r.fulfill(status=503))
        def menu():
            page.locator('.ant-dropdown-trigger').first.click()
            page.get_by_role('menuitem').filter(has_text='PDF').first.click()
        menu()
        with page.expect_download() as dl: page.get_by_role('button',name='下载图像 PDF').click()
        dl.value.save_as(root/('image-fallback.pdf' if key=='grid-slate' else 'fallback-'+key+'.pdf'))
        menu()
        # Intercept only the system print dialog; exercise the actual iframe render.
        page.context.add_init_script('window.print = () => { document.body.dataset.printRequested = "yes" }')
        page.get_by_role('button',name='打印 / 另存 PDF').click()
        frame=page.frame_locator('iframe').last
        frame.locator('[data-print-requested=yes]').wait_for(state='attached')
        print_frame=next(f for f in page.frames if f.url.endswith('/export.html'))
        assert print_frame.locator('.resume-preview-paper--page').count()==pages.count()
        page.unroute(pdf_url)
        # Record the visible text lines in each paper window, in unscaled paper coordinates.
        lines=pages.evaluate_all("""papers => papers.map(paper => {
          const box=paper.getBoundingClientRect(), win=paper.querySelector('.resume-preview-page-window').getBoundingClientRect();
          const rows=[];
          for(const el of paper.querySelectorAll('[data-work-layout] .resume-template__paragraph')) {
            const walker=document.createTreeWalker(el,NodeFilter.SHOW_TEXT); let node;
            while(node=walker.nextNode()) for(let i=0;i<node.length;i++) {
              const range=document.createRange();range.setStart(node,i);range.setEnd(node,i+1);
              const r=range.getBoundingClientRect(),mid=(r.top+r.bottom)/2;
              if(mid<win.top||mid>=win.bottom)continue;
              let row=rows.at(-1);
              if(!row||Math.abs(row.top-(r.top-box.top))>1){row={top:r.top-box.top,left:r.left-box.left,text:''};rows.push(row)}
              row.text+=node.data[i];
            }
          }return rows;
        })""")
        (root/f'{key}-lines.json').write_text(json.dumps(lines,ensure_ascii=False),encoding='utf-8')
        anchors=pages.evaluate_all("""papers=>papers.map(paper=>{
          const win=paper.querySelector('.resume-preview-page-window').getBoundingClientRect(), box=paper.getBoundingClientRect()
          return Array.from(paper.querySelectorAll('[data-work-layout] .resume-template__entry-meta,[data-work-layout] h3')).flatMap(el=>{
             const range=document.createRange();range.selectNodeContents(el);const r=range.getBoundingClientRect();
             return r.top>=win.top&&r.bottom<=win.bottom?[{top:r.top-box.top,left:r.left-box.left,text:el.textContent}]:[];
          })
        })""")
        (root/f'{key}-anchors.json').write_text(json.dumps(anchors,ensure_ascii=False),encoding='utf-8')
        print(key,pages.count(),flush=True)
    b.close()
