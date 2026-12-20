WITH RECURSIVE candidates(key, suffix) AS (
    VALUES ('date-rail'::text, 0)
    UNION ALL
    SELECT 'date-rail-builtin-' || (suffix + 1), suffix + 1
    FROM candidates c
    WHERE EXISTS (SELECT 1 FROM resume_templates t WHERE t.key = c.key AND NOT t.built_in)
)
INSERT INTO resume_templates (key, name, summary, category, layout, theme_json, preview_json, built_in, deleted, created_at, updated_at)
SELECT candidate.key, '{"zh":"日期轨道","en":"Date rail"}', '{"zh":"日期独立成列，纵向扫读任职经历。","en":"Dates form a rail alongside each work entry."}', '{"zh":"日期轨道","en":"Date rail"}', 'date-rail', '{"pageBackground":"#ffffff","borderColor":"rgba(31, 41, 55, 0.12)","mutedText":"rgba(31, 41, 55, 0.6)","accent":"#1f2937","accentSoft":"rgba(31, 41, 55, 0.08)","accentText":"#1f2937","heroBackground":"linear-gradient(180deg, #f3f4f6, #ffffff)","heroText":"#111827","heroMuted":"rgba(31, 41, 55, 0.66)","railBackground":"linear-gradient(180deg, rgba(249, 250, 251, 0.96), rgba(255, 255, 255, 0.98))","panelBackground":"rgba(31, 41, 55, 0.06)"}', '{"canvasBackground":"linear-gradient(180deg, rgba(247, 248, 250, 0.92), rgba(255, 255, 255, 0.92))","sheetBackground":"#ffffff","heroBackground":"#eef2f7","asideBackground":"rgba(31, 41, 55, 0.08)","lineColor":"rgba(31, 41, 55, 0.14)"}', true, false, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM candidates candidate
WHERE NOT EXISTS (SELECT 1 FROM resume_templates t WHERE t.key = candidate.key)
  AND EXISTS (SELECT 1 FROM resume_templates WHERE built_in AND NOT deleted)
ON CONFLICT (key) DO NOTHING;

WITH RECURSIVE candidates(key, suffix) AS (
    VALUES ('project-case'::text, 0)
    UNION ALL
    SELECT 'project-case-builtin-' || (suffix + 1), suffix + 1
    FROM candidates c
    WHERE EXISTS (SELECT 1 FROM resume_templates t WHERE t.key = c.key AND NOT t.built_in)
)
INSERT INTO resume_templates (key, name, summary, category, layout, theme_json, preview_json, built_in, deleted, created_at, updated_at)
SELECT candidate.key, '{"zh":"项目案例","en":"Project casebook"}', '{"zh":"全宽项目区优先展示成果，再呈现其余经历。","en":"Full-width project stories precede supporting experience."}', '{"zh":"项目案例","en":"Project casebook"}', 'project-case', '{"pageBackground":"#ffffff","borderColor":"rgba(20, 33, 61, 0.08)","mutedText":"rgba(57, 47, 90, 0.58)","accent":"#392f5a","accentSoft":"rgba(57, 47, 90, 0.1)","accentText":"#392f5a","heroBackground":"linear-gradient(160deg, rgba(37, 28, 58, 0.98), rgba(71, 52, 108, 0.92))","heroText":"#f8f3ff","heroMuted":"rgba(248, 243, 255, 0.72)","railBackground":"linear-gradient(180deg, rgba(244, 239, 252, 0.78), rgba(255, 255, 255, 0.95))","panelBackground":"rgba(255, 255, 255, 0.09)"}', '{"canvasBackground":"linear-gradient(180deg, rgba(247, 240, 255, 0.86), rgba(241, 234, 252, 0.7))","sheetBackground":"#ffffff","heroBackground":"linear-gradient(135deg, #2f2146, #58417f)","asideBackground":"rgba(57, 47, 90, 0.14)","lineColor":"rgba(57, 47, 90, 0.16)"}', true, false, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM candidates candidate
WHERE NOT EXISTS (SELECT 1 FROM resume_templates t WHERE t.key = candidate.key)
  AND EXISTS (SELECT 1 FROM resume_templates WHERE built_in AND NOT deleted)
ON CONFLICT (key) DO NOTHING;
