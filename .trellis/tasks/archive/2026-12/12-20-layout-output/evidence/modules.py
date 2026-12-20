"""Exercise the editor, persistence, private templates, and binary outputs against the native stack."""
import json, os, secrets, sys, urllib.request
from pathlib import Path
os.environ["LAYOUT_TEMPLATES"] = ""
from verify import api, base, data, headers, catalog, token
from playwright.sync_api import sync_playwright
import pypdfium2 as pdf
from PIL import Image

dst = Path(__file__).resolve().parent / "modules"
dst.mkdir(exist_ok=True)
private = "frozen-" + secrets.token_hex(4)
template = dict(key=private, name="冻结样例", summary="验收", category="实验", layout="classic",
                theme=catalog[0]["theme"].copy(), preview=catalog[0]["preview"])
template["theme"]["accent"] = "#336699"
api("/templates", template)
detail = api("/resumes", {"templateKey":private,"title":"模块样张"})
rid = detail["id"]
path = "/resumes/"+rid
content = dict(data["content"])
content["education"] = [dict(school="示例大学", degree="硕士",major="计算机",startDate="2010",endDate="2014",description="教育正文。")]*2
content["projectExperience"] = [dict(name="示例项目", role="架构师",startDate="2022",endDate="2024",description="项目正文。")]*2
content["skills"] = [dict(name="Python", level="熟练")]
content["certificates"] = [dict(name="执业证书", issuer="示例机构", issuedAt="2020", credentialId="EX123")]
content["honors"] = [dict(title="创新奖", issuer="示例机构", awardedAt="2019", description="获奖描述。")]
content["workExperience"] = content["workExperience"][:1]
req = dict(title="模块样张",templateKey=private,content=content,layout=data["layout"])
api(path,req,"PUT")
markup = urllib.request.urlopen("http://127.0.0.1:8080/index.html").read()
with sync_playwright() as pw:
    exe = next((Path(os.environ["LOCALAPPDATA"])/"ms-playwright/chromium_headless_shell-1223").rglob("chrome-headless-shell.exe"))
    browser = pw.chromium.launch(executable_path=str(exe))
    page = browser.new_page(viewport=dict(width=1440,height=1000), locale="zh-CN")
    page.add_init_script('localStorage.setItem("smart-resume-access-token",'+json.dumps(token)+')')
    page.route("**/app/resumes/*",lambda route:route.fulfill(body=markup,content_type="text/html"))
    page.goto(base+"/app/resumes/"+rid)
    cards = page.locator(".resume-editor-preview .resume-preview-paper--page")
    cards.first.wait_for()
    cards.first.locator('[data-layout-module="education"] h3').first.click()
    ctl=page.locator(".work-layout-controls")
    module=ctl.locator("select").first
    position=ctl.locator("select").last
    assert module.input_value()=="education"
    position.select_option("below")
    ctl.locator("input").first.fill("17")
    ctl.locator("input").last.fill("26")
    module.select_option("projectExperience")
    position.select_option("right")
    ctl.locator("input").first.fill("2")
    ctl.locator("input").last.fill("4")
    for key in ["personalInfo","skills","summary","certificates","honors","workExperience"]:
        module.select_option(key)
        assert ctl.locator("input").count()>=1
        if key in ["skills","personalInfo"]:
            position.select_option("end")
            ctl.locator("input").first.fill("8")
            ctl.locator("input").last.fill("9")
        if key in ["certificates","honors"]:
            position.select_option("below")
            ctl.locator("input").last.fill("7")
    module.select_option("summary")
    position.select_option("center")
    ctl.locator("input").first.fill("12")
    module.select_option("projectExperience")
    ctl.get_by_role("button",name="重置本模块").click()
    assert position.input_value()==""
    module.select_option("education")
    assert position.input_value()=="below" and ctl.locator("input").first.input_value()=="17"
    module.select_option("projectExperience")
    position.select_option("right")
    ctl.locator("input").first.fill("2")
    ctl.locator("input").last.fill("4")
    page.wait_for_timeout(1600)
    page.reload()
    cards.first.wait_for()
    saved=api(path)["layout"]
    assert saved["sectionRules"]["education"]==dict(datePosition="below",bodyGap=17,entryGap=26)
    assert saved["sectionRules"]["projectExperience"]==dict(datePosition="right",bodyGap=2,entryGap=4)
    assert saved["sectionRules"]["summary"]==dict(align="center",bodyGap=12)
    for key in ["personalInfo","skills"]:
        assert saved["sectionRules"][key]==dict(align="end",bodyGap=8,entryGap=9)
    for key in ["certificates","honors"]:
        assert saved["sectionRules"][key]["datePosition"]=="below" and saved["sectionRules"][key]["entryGap"]==7
    for key, direction in [("education","below"),("projectExperience","right")]:
        header = cards.locator('[data-layout-module="'+key+'"] .resume-template__entry-topline').first
        assert header.locator(".resume-template__entry-meta").evaluate("""(m,direction)=>{
          const head=m.parentElement.querySelector('.resume-template__entry-head').getBoundingClientRect(),date=m.getBoundingClientRect();
          return direction==='below'?date.top>=head.bottom-1:date.left>=head.right-1;
        }""",direction)
    snap=api(path+"/versions",{}); version=path+"/versions/"+snap["id"]
    share=api(path+"/shares",dict(title="冻结",mode="SNAPSHOT"))
    pub="/public/shares/"+share["shareCode"]
    for action in ["changed","deleted"]:
        if action=="changed":
            template["theme"]["accent"]="#993300"
            api("/templates/"+private,template,"PUT")
            recolored=api(path+"/shares",dict(title="改色后快照",mode="SNAPSHOT"))
            assert api("/public/shares/"+recolored["shareCode"])["resolvedTemplate"]["theme"]["accent"]=="#993300"
        else:
            api("/templates/"+private,None,"DELETE")
        assert api(pub)["resolvedTemplate"]["theme"]["accent"]=="#336699"
        assert api(version)["snapshot"]["resolvedTemplate"]["theme"]["accent"]=="#336699"
    restored=api(version+"/restore",{});assert restored["resolvedTemplate"]["theme"]["accent"]=="#336699"
    assert api(path,{**req,"layout":saved},"PUT")["resolvedTemplate"]["theme"]["accent"]=="#336699"
    assert api(path+"/copy",{"title":"模板副本"})["resolvedTemplate"]["theme"]["accent"]=="#336699"
    changed=api(path,{**req,"templateKey":"grid-slate","layout":saved},"PUT")
    assert changed["resolvedTemplate"]["key"]=="grid-slate"
    url=base+share["sharePath"]
    page.route(url,lambda r:r.fulfill(body=markup,content_type="text/html"))
    page.goto(url)
    papers=page.locator(".resume-preview-pages").first.locator(".resume-preview-paper--page")
    papers.first.wait_for();page.evaluate("document.fonts.ready")
    for n in range(papers.count()):papers.nth(n).screenshot(path=dst/f"preview-{n+1}.png")
    anchors=papers.evaluate_all("""papers => papers.map(p=>{
      const paper=p.getBoundingClientRect(), win=p.querySelector('.resume-preview-page-window').getBoundingClientRect()
      const targets=p.querySelectorAll('[data-layout-module] h1,[data-layout-module] h3,[data-layout-module] .resume-template__entry-meta,[data-layout-module] .resume-template__paragraph,[data-layout-module] .resume-template__inline-list')
      return [...targets].flatMap(el=>{
        const range=document.createRange();range.selectNodeContents(el)
        const rect=[...range.getClientRects()].find(r=>r.width>2 && r.top>=win.top && r.bottom<=win.bottom)
        return rect?[{module:el.closest('[data-layout-module]').dataset.layoutModule,text:el.textContent.slice(0,24),x:rect.left-paper.left,y:rect.top-paper.top,width:Math.min(110,rect.width),height:Math.min(18,rect.height)}]:[]
      })
    })""")
    (dst/"anchors.json").write_text(json.dumps(anchors,ensure_ascii=False),encoding="utf8")
    for fmt in ["pdf","docx"]:(dst/("server."+fmt)).write_bytes(api(pub+"/export/"+fmt,binary=True))
    page.route("**/api/public/shares/*/export/pdf",lambda r:r.fulfill(status=503))
    page.locator(".ant-dropdown-trigger").first.click()
    page.get_by_role("menuitem").filter(has_text="PDF").first.click()
    with page.expect_download() as dl:page.get_by_role("button",name="下载图像 PDF").click()
    dl.value.save_as(dst/"fallback.pdf")
    for key in ["server","fallback"]:
        doc=pdf.PdfDocument(dst/(key+".pdf"))
        assert len(doc)==papers.count()
        for n,p in enumerate(doc):
            img=p.render(scale=96/72).to_pil().convert("RGB")
            img.save(dst/f"{key}-{n+1}.png")
    a=Image.open(dst/"preview-1.png").convert("RGB")
    pair=Image.new("RGB",(a.width*3,a.height))
    for i,f in enumerate(["preview-1","server-1","fallback-1"]):
        pair.paste(Image.open(dst/(f+".png")).resize(a.size),(i*a.width,0))
    pair.save(dst/"comparison.png")
    (dst/"verification.json").write_text(json.dumps(dict(rules=saved, pages=papers.count(), snapshot_after_recolor=True,
        snapshot_after_delete=True, restored_saved_and_copied=True),indent=2),encoding="utf8")
    # Job for the isolated browser print test, held only in the disposable build tree.
    job=Path("backend/target/module-print-job.json")
    job.write_text(json.dumps({"resume":api(pub),"templates":[api(pub)["resolvedTemplate"]],"language":"zh-CN"}),encoding="utf8")
    browser.close()
