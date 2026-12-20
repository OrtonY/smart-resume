"""Run with py capture.py <frontend/dist>. All resume/API data are synthetic."""
import json, sys, mimetypes
from pathlib import Path
from playwright.sync_api import sync_playwright
d = Path(__file__).resolve().parent
dist = Path(sys.argv[1]).resolve()
content = dict(personalInfo=dict(fullName="林示例", headline="平台工程师", email="demo@example.invalid", city="上海", phone="", website="", age="", expectedSalary=""), personalSummary="中文长文本跨页校样", education=[], skills=[], projectExperience=[], honors=[], certificates=[])
content["workExperience"] = [dict(company=f"第{i:02}段·跨区域基础设施与可观测性工程中心", role="高级平台工程师", startDate="2021-01", endDate="2023-12", description="负责跨区域多语言数据处理与长文本排版验证，持续跟踪可靠性指标和回归测试。"*5+f"段末{i:02}") for i in range(1,11)]
resume = dict(id="fixture", title="合成跨页样张", content=content, layout=dict(sectionOrder=["workExperience"],hiddenSections=[]), templateKey="grid-slate", updatedAt="2026-12-20T00:00:00Z", deletedAt=None)
(d/"fixture.json").write_text(json.dumps(resume,ensure_ascii=False,indent=2), encoding="utf-8")
catalog=json.loads((dist/"templates/catalog.json").read_text(encoding="utf-8-sig"))
def route(r):
    from urllib.parse import urlparse
    path=urlparse(r.request.url).path
    if "/api/" in path:
        if "pdf" in path: return r.fulfill(status=503,body="baseline fallback")
        data=({"hasPassword":False} if path.endswith("/access") else catalog if "template" in path else resume if "shares" in path else {"initialized":True,"registrationEnabled":False})
        if path.endswith("/fixture"): data=resume
        if path.endswith("/resumes"): data=dict(items=[resume],total=1,page=1,pageSize=10,totalPages=1)
        if "session" in path: data=dict(user=dict(id="demo",username="demo",displayName="示例",role="USER"),registrationEnabled=False)
        if path.endswith(("/shares","/versions")): data=[]
        return r.fulfill(json={"success":True,"data":data})
    file = dist/path.lstrip("/")
    if not file.is_file(): file=dist/"index.html"
    return r.fulfill(body=file.read_bytes(),content_type=("text/javascript" if file.suffix==".js" else mimetypes.guess_type(str(file))[0] or "application/octet-stream"))
with sync_playwright() as p:
    b=p.chromium.launch(channel="chrome",args=["--disable-gpu"])
    page=b.new_page(viewport=dict(width=1440,height=1000),locale="zh-CN")
    page.route("**/*",route)
    page.goto("http://localhost:4281/share/demo")
    page.wait_for_selector(".resume-preview-paper--page",timeout=12000)
    page.evaluate("document.fonts.ready")
    pages=page.locator(".resume-preview-pages").first.locator(".resume-preview-paper--page")
    print("visible pages",pages.count(),"chrome",b.version)
    for i in range(min(2,pages.count())): pages.nth(i).screenshot(path=d/f"preview-{i+1}.png")
    page.locator(".ant-dropdown-trigger").first.click()
    with page.expect_download(timeout=30000) as dl: page.get_by_role("menuitem").filter(has_text="PDF").first.click()
    dl.value.save_as(d/"fallback.pdf")
    page.goto("http://localhost:4281/export.html")
    page.evaluate("payload => window.smartResumeExportRender(payload)", dict(resume=resume,templates=catalog,language="zh-CN"))
    page.pdf(path=d/"print-harness.pdf",format="A4", print_background=True,margin=dict(top="0",bottom="0",left="0",right="0"))
    page.add_init_script("localStorage.setItem('smart-resume-access-token','fixture')")
    page.goto("http://localhost:4281/app/resumes/fixture")
    page.wait_for_selector(".resume-preview-paper--page",timeout=12000)
    page.screenshot(path=d/"editor.png")
    visible=page.locator(".resume-editor-preview .resume-preview-paper--page")
    for i in range(min(2,visible.count())): visible.nth(i).screenshot(path=d/f"editor-page-{i+1}.png")
    cdp=page.context.new_cdp_session(page)
    cdp.send("DOM.enable")
    cdp.send("CSS.enable")
    root=cdp.send("DOM.getDocument")["root"]["nodeId"]
    node=cdp.send("DOM.querySelector",dict(nodeId=root,selector=".resume-editor-preview .resume-template__entry-meta"))
    if node["nodeId"]:
        print("date fonts",cdp.send("CSS.getPlatformFontsForNode",node))
    print("editor page count",visible.count())
    result={"chromium":b.version,"viewport":[1440,1000],"device_pixel_ratio":page.evaluate("devicePixelRatio"),"editor_pages":visible.count(),"fonts":{}}
    for label,selector in [("date",".resume-template__entry-meta"),("body",".resume-template__entry > .resume-template__paragraph"),("name",".resume-template h1")]:
        node=cdp.send("DOM.querySelector",dict(nodeId=root,selector=".resume-editor-preview "+selector))
        if node["nodeId"]: result["fonts"][label]=cdp.send("CSS.getPlatformFontsForNode",node)["fonts"]
    (d/"browser.json").write_text(json.dumps(result,ensure_ascii=False,indent=2),encoding="utf-8")
    page.locator(".resume-editor-shell__actions--desktop .ant-dropdown-trigger").filter(has=page.locator(".anticon-download")).click()
    with page.expect_download() as dl: page.get_by_role("menuitem").filter(has_text="JSON").click()
    dl.value.save_as(d/"visible-content.json")
    exported=json.loads((d/"visible-content.json").read_text(encoding="utf-8-sig"))
    assert exported["workExperience"] == content["workExperience"] and "layout" not in exported
    b.close()
