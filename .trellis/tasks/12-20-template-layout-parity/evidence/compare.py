"""Compare at CSS A4 resolution. Requires pypdfium2 and Pillow."""
from pathlib import Path
import json, hashlib
import pypdfium2 as pdfium
from PIL import Image, ImageChops, ImageStat

root = Path(__file__).resolve().parent
results = {}
for filename, prefix in [("fallback.pdf","pdf"),("print-harness.pdf","print")]:
    pdf = pdfium.PdfDocument(root / filename)
    summary = {"pages": len(pdf), "sha256": hashlib.sha256((root / filename).read_bytes()).hexdigest(), "sample": []}
    for i in range(len(pdf)):
        page = pdf[i]
        text = page.get_textpage().get_text_range()
        entry = {"page": i+1, "width_height_pt": page.get_size(), "text_chars": len(text), "end_markers": [f"段末{n:02}" for n in range(1,11) if f"段末{n:02}" in text.replace(" ","")]}
        if i < 2:
            ref=Image.open(root / f"preview-{i+1}.png").convert("RGB")
            actual=page.render(scale=96/72).to_pil().convert("RGB").resize(ref.size)
            actual.save(root / f"{prefix}-{i+1}.png")
            entry["preview_size"]=ref.size
            entry["mean_abs_rgb"]=[round(x,2) for x in ImageStat.Stat(ImageChops.difference(ref,actual)).mean]
        summary["sample"].append(entry)
    results[filename] = summary
(root/"comparison.json").write_text(json.dumps(results,ensure_ascii=False,indent=2),encoding="utf-8")
print(json.dumps(results, ensure_ascii=False))
