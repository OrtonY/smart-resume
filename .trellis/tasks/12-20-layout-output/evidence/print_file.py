"""Render the print entry point through Chrome before native-print.ps1."""
from pathlib import Path
import json
from playwright.sync_api import sync_playwright
import pypdfium2 as pdf
root=Path(__file__).resolve().parent/"modules"
job=json.loads(Path("backend/target/module-print-job.json").read_text(encoding="utf8"))
with sync_playwright() as pw:
    browser = pw.chromium.launch(channel="chrome")
    page = browser.new_page()
    page.goto("http://127.0.0.1:8080/export.html")
    page.evaluate("job=>window.smartResumeExportRender(job)",job)
    page.pdf(path=str(root/"chrome-print.pdf"),format="A4",print_background=True,margin={side:"0" for side in ["left","right","top","bottom"]})
    browser.close()
doc=pdf.PdfDocument(root/"chrome-print.pdf")
for i,p in enumerate(doc):
    p.render(scale=2).to_pil().save(f"backend/target/native-print-{i+1}.png")
Path("backend/target/native-print-count.txt").write_text(str(len(doc)))
print(len(doc),"pages prepared for the Windows spooler")
