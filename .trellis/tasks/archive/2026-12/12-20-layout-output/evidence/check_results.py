"""Check the saved measurements and return a failing exit status on regressions."""
import json
from pathlib import Path

root = Path(__file__).resolve().parent
load = lambda name: json.loads((root / name).read_text(encoding="utf8"))
comparison = load("comparison.json")
legacy = load("legacy.json")
edges = load("edges.json")
templates = ["grid-slate", "ink-flow", "north-star", "pure-form", "date-rail", "project-case"]
errors = []
rows = []
for key in templates:
    fallback = "image-fallback" if key == "grid-slate" else "fallback-" + key
    for name in [key, fallback]:
        result = comparison[name]
        pages = result["pages"]
        displacements = [abs(value) for page in pages for pair in page["sampled_body_and_header_shifts_css_px"] for value in pair]
        if result["pdf_pages"] != result["preview_pages"] or not displacements or max(displacements) > 2:
            errors.append(name + ": page count or registration")
        markers = [marker for page in pages for marker in page["end_markers"]]
        expected = [f"{i:02d}" for i in range(1, 11)] if name == key else []
        if markers != expected or any(page.get("unmatched_body_lines") for page in pages):
            errors.append(name + ": markers or line breaks")
        rows.append({"file": name, "pages": len(pages), "max_shift_px": max(displacements), "checked_body_lines": sum(p.get("expected_body_lines", 0) for p in pages)})
for name, result in legacy.items():
    if result["baseline_pages"] != result["current_pages"] or any(result["changed_bounds"]):
        errors.append(name + ": legacy pixels")
for name, result in edges.items():
    if not all(value for key, value in result.items() if key != "pages"):
        errors.append(name + ": edge fixture")
for result in load("word.json"):
    if result["complete_descriptions"] != 10:
        errors.append(result["template"] + ": Word text")
(root / "acceptance.json").write_text(json.dumps({"measurements": rows, "failures": errors}, indent=2), encoding="utf8")
print(rows, errors)
raise SystemExit(bool(errors))
