"""Compare the actual print jobs, Word text and section geometry measurements."""
import json, re
from pathlib import Path
from zipfile import ZipFile
import xml.etree.ElementTree as ET
import pypdfium2 as pdf
from PIL import Image, ImageChops, ImageStat
root=Path(__file__).resolve().parent
d=root/"modules"
results={}
for name in ["server","fallback","chrome-print","windows-print","server.word"]:
    doc=pdf.PdfDocument(d/(name+".pdf"))
    rows=[]
    for n,page in enumerate(doc):
        im=Image.open(d/f"preview-{n+1}.png").convert("RGB") if (d/f"preview-{n+1}.png").exists() else None
        img=page.render(scale=96/72).to_pil().convert("RGB")
        text=page.get_textpage().get_text_range()
        rows.append({"size_pt":page.get_size(),"text_chars":len(text),"mean_abs_rgb": [round(x,2) for x in ImageStat.Stat(ImageChops.difference(im,img.resize(im.size))).mean] if im else None})
    results[name]=rows
for key in ["server","fallback"]:
    for i,anchors in enumerate(json.loads((d/"anchors.json").read_text(encoding="utf8"))):
        ref=Image.open(d/f"preview-{i+1}.png").convert("L")
        img=Image.open(d/f"{key}-{i+1}.png").convert("L").resize(ref.size)
        shifts=[]
        for a in anchors:
            x,y,w,h=[round(a[k]) for k in ["x","y","width","height"]]
            patch=ref.crop((x,y,x+w,y+h))
            if ImageStat.Stat(patch).stddev[0]<5: continue
            def diff(pos):
                dx,dy=pos
                return ImageStat.Stat(ImageChops.difference(patch,img.crop((x+dx,y+dy,x+w+dx,y+h+dy)))).mean[0]
            dx,dy=min(((x,y) for x in range(-5,6) for y in range(-5,6)),key=diff)
            shifts.append({"module":a["module"],"text":a["text"],"dx":dx,"dy":dy})
        results[key][i]["anchor_shifts"]=shifts
server=pdf.PdfDocument(d/"server.pdf")
chrome=pdf.PdfDocument(d/"chrome-print.pdf")
assert [p.get_textpage().get_text_range() for p in server]==[p.get_textpage().get_text_range() for p in chrome]
assert len(results["windows-print"])==len(server)
with ZipFile(d/"server.docx") as z:
    xml=ET.fromstring(z.read("word/document.xml"))
w="{http://schemas.openxmlformats.org/wordprocessingml/2006/main}"
paragraphs=[("".join(p.itertext()),p) for p in xml.iter(w+"p")]
rows=[]
for text,p in paragraphs:
    if text in ["2010 – 2014","硕士 · 计算机","架构师"] or "2022 – 2024" in text:
        space=p.find(w+"pPr/"+w+"spacing")
        rows.append({"text":text,"after_twips":None if space is None else space.get(w+"after")})
assert any(r["text"]=="2010 – 2014" and r["after_twips"]=="255" for r in rows),rows
assert any(r["text"]=="架构师" and r["after_twips"]=="30" for r in rows),rows
results["docx_spacing"]=rows
fixture=json.loads((root.parent.parent/"12-20-template-layout-parity/evidence/fixture.json").read_text(encoding="utf8"))
for name,path in [("ink_before",d/"ink-before.word.pdf"),("ink_after",root/"word/ink-flow-word.pdf")]:
    pages=pdf.PdfDocument(path)
    text=[p.get_textpage().get_text_range() for p in pages]
    descriptions=sum("".join(item["description"].split()) in "".join("".join(text).split()) for item in fixture["content"]["workExperience"])
    assert descriptions==10
    results[name]={"pages":len(pages),"descriptions":descriptions,"markers":[re.findall(r"段末\s*(\d{2})",t) for t in text]}
(d/"output-matrix.json").write_text(json.dumps(results,ensure_ascii=False,indent=2),encoding="utf8")
assert all(max(abs(a["dx"]), abs(a["dy"])) <= 2 for key in ["server","fallback"] for row in results[key] for a in row["anchor_shifts"])
print(results["ink_before"],results["ink_after"],rows)
