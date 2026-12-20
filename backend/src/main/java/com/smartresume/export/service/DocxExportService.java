package com.smartresume.export.service;

import com.smartresume.common.exception.AppException;
import com.smartresume.resume.dto.ResumeDtos.CertificateItem;
import com.smartresume.resume.dto.ResumeDtos.EducationItem;
import com.smartresume.resume.dto.ResumeDtos.HonorItem;
import com.smartresume.resume.dto.ResumeDtos.PersonalInfo;
import com.smartresume.resume.dto.ResumeDtos.ProjectExperienceItem;
import com.smartresume.resume.dto.ResumeDtos.ResumeContentPayload;
import com.smartresume.resume.dto.ResumeDtos.ResumeDetailResponse;
import com.smartresume.resume.dto.ResumeDtos.ResumeLayoutPayload;
import com.smartresume.resume.dto.ResumeDtos.WorkLayout;
import com.smartresume.resume.dto.ResumeDtos.SkillItem;
import com.smartresume.resume.dto.ResumeDtos.WorkExperienceItem;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.apache.poi.xwpf.usermodel.ParagraphAlignment;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class DocxExportService {

    private static final List<String> DEFAULT_SECTION_ORDER = List.of(
        "education",
        "summary",
        "workExperience",
        "projectExperience",
        "skills",
        "honors",
        "certificates"
    );
    private static final List<String> SPLIT_SIDEBAR_SECTIONS = List.of("skills", "honors", "certificates");
    private static final List<String> SPLIT_MAIN_SECTIONS = List.of("summary", "workExperience", "projectExperience", "education");
    private static final List<String> EDITORIAL_MAIN_SECTIONS = List.of("workExperience", "projectExperience");
    private static final List<String> EDITORIAL_NOTES_SECTIONS = List.of("education", "skills", "honors", "certificates");
    private static final String DATE_RANGE_SEPARATOR = " – ";

    private final MarkdownToDocxRenderer markdownRenderer;
    private final DocxResumeWriter writer;

    public DocxExportService() {
        this(new MarkdownToDocxRenderer(), new DocxResumeWriter());
    }

    DocxExportService(MarkdownToDocxRenderer markdownRenderer, DocxResumeWriter writer) {
        this.markdownRenderer = markdownRenderer;
        this.writer = writer;
    }

    public byte[] exportResumeDocx(ResumeDetailResponse resume, String languageTag) {
        try (XWPFDocument document = new XWPFDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            writer.configureDocument(document);
            ResumeContentPayload content = resume == null ? null : resume.content();
            ExportLanguage language = resolveLanguage(languageTag);
            writeResume(document, resume, content, language);
            document.write(output);
            return output.toByteArray();
        } catch (IOException | RuntimeException exception) {
            org.slf4j.LoggerFactory.getLogger(DocxExportService.class).error("DOCX rendering failed", exception);
            throw AppException.of(HttpStatus.INTERNAL_SERVER_ERROR, "error.export.docxGenerationFailed");
        }
    }

    private void writeResume(
        XWPFDocument document,
        ResumeDetailResponse resume,
        ResumeContentPayload content,
        ExportLanguage language
    ) {
        switch (resolveTemplateLayout(resume)) {
            case DATE_RAIL, CLASSIC -> writeClassicResume(document, resume, content, language);
            case PROJECT_CASE -> {
                writeMasthead(document, resume, content, HeaderVariant.CLASSIC);
                var sections = new java.util.ArrayList<>(visibleSectionOrder(resume.layout()));
                if (sections.remove("projectExperience")) sections.add(0, "projectExperience");
                writeSections(document, sections, content, language, resume);
            }
            case TWO_COLUMN -> writeSplitResume(document, resume, content, language);
            case EDITORIAL -> writeEditorialResume(document, resume, content, language);
            case MINIMAL -> writeMinimalResume(document, resume, content, language);
        }
    }

    private void writeMinimalResume(
        XWPFDocument document,
        ResumeDetailResponse resume,
        ResumeContentPayload content,
        ExportLanguage language
    ) {
        writeMasthead(document, resume, content, HeaderVariant.MINIMAL);
        writeSections(document, visibleSectionOrder(resume == null ? null : resume.layout()), content, language, resume);
    }

    private void writeClassicResume(
        XWPFDocument document,
        ResumeDetailResponse resume,
        ResumeContentPayload content,
        ExportLanguage language
    ) {
        writeMasthead(document, resume, content, HeaderVariant.CLASSIC);
        writeSections(document, visibleSectionOrder(resume == null ? null : resume.layout()), content, language, resume);
    }

    private void writeSplitResume(
        XWPFDocument document,
        ResumeDetailResponse resume,
        ResumeContentPayload content,
        ExportLanguage language
    ) {
        XWPFTable table = writer.createSplitTable(document, "FFF2E8");
        XWPFTableCell sidebar = table.getRow(0).getCell(0);
        XWPFTableCell main = table.getRow(0).getCell(1);
        PersonalInfo info = content == null ? null : content.personalInfo();
        writer.writeSplitHeaderCell(sidebar, resolveName(resume), info == null ? null : info.headline(), info == null ? null : info.avatar());
        styleTextBlock(sidebar.getParagraphs(), 0, sectionRules(resume, "personalInfo"));
        writeContactStack(sidebar, content);
        List<String> ordered = visibleSectionOrder(resume == null ? null : resume.layout());
        writeSections(sidebar, filterSections(ordered, SPLIT_SIDEBAR_SECTIONS), content, language, resume);
        writeSections(main, filterSections(ordered, SPLIT_MAIN_SECTIONS), content, language, resume);
    }

    private void writeEditorialResume(
        XWPFDocument document,
        ResumeDetailResponse resume,
        ResumeContentPayload content,
        ExportLanguage language
    ) {
        writeMasthead(document, resume, content, HeaderVariant.EDITORIAL);
        if (content != null && visibleSectionOrder(resume.layout()).contains("summary") && !isBlank(content.personalSummary())) {
            writer.writeEditorialSummaryPanel(document, language.summaryTitle(), content.personalSummary(), markdownRenderer);
            var panel = document.getTables().getLast().getRow(0).getCell(0);
            styleTextBlock(panel.getParagraphs(), 0, sectionRules(resume, "summary"));
        }

        List<String> ordered = visibleSectionOrder(resume == null ? null : resume.layout());
        boolean hasNotes = content != null && (
            ordered.contains("education") && safeList(content.education()).stream().anyMatch(this::hasEducationContent)
            || ordered.contains("skills") && safeList(content.skills()).stream().anyMatch(this::hasSkillContent)
            || ordered.contains("honors") && safeList(content.honors()).stream().anyMatch(this::hasHonorContent)
            || ordered.contains("certificates") && safeList(content.certificates()).stream().anyMatch(this::hasCertificateContent));
        if (!hasNotes) {
            // Word can move a tall two-cell row to a fresh page even when the second cell is empty.
            writeSections(document, filterSections(ordered, EDITORIAL_MAIN_SECTIONS), content, language, resume);
            return;
        }

        XWPFTable table = writer.createEditorialTable(document);
        XWPFTableCell main = table.getRow(0).getCell(0);
        XWPFTableCell notes = table.getRow(0).getCell(1);
        writeSections(main, filterSections(ordered, EDITORIAL_MAIN_SECTIONS), content, language, resume);
        writeSections(notes, filterSections(ordered, EDITORIAL_NOTES_SECTIONS), content, language, resume);
    }

    private void writeMasthead(
        XWPFDocument document,
        ResumeDetailResponse resume,
        ResumeContentPayload content,
        HeaderVariant variant
    ) {
        PersonalInfo info = content == null ? null : content.personalInfo();
        String headline = info == null ? null : info.headline();
        List<DocxResumeWriter.ContactItem> items = info == null ? List.of() : contactItems(info);
        String avatar = info == null ? null : info.avatar();
        switch (variant) {
            case CLASSIC -> writer.writeClassicMasthead(document, resolveName(resume), headline, items, avatar);
            case EDITORIAL -> writer.writeEditorialMasthead(document, resolveName(resume), headline, items, avatar);
            case MINIMAL -> writer.writeMasthead(document, resolveName(resume), headline, items, avatar);
        }
        var identity = document.getTables().getLast().getRow(0).getCell(0);
        styleTextBlock(identity.getParagraphs(), 0, sectionRules(resume, "personalInfo"));
    }

    private void writeContactStack(XWPFTableCell cell, ResumeContentPayload content) {
        PersonalInfo info = content == null ? null : content.personalInfo();
        if (info == null) {
            return;
        }
        writer.writeContactStack(cell, contactItems(info));
    }

    private List<DocxResumeWriter.ContactItem> contactItems(PersonalInfo info) {
        return List.of(
            new DocxResumeWriter.ContactItem("电话", valueOrEmpty(info.phone())),
            new DocxResumeWriter.ContactItem("邮箱", valueOrEmpty(info.email())),
            new DocxResumeWriter.ContactItem("城市", valueOrEmpty(info.city())),
            new DocxResumeWriter.ContactItem("链接", valueOrEmpty(info.website())),
            new DocxResumeWriter.ContactItem("期望薪资", valueOrEmpty(info.expectedSalary())),
            new DocxResumeWriter.ContactItem("年龄", formatAge(info.age()))
        );
    }

    private void writeSections(
        XWPFDocument document,
        List<String> sections,
        ResumeContentPayload content,
        ExportLanguage language,
        ResumeDetailResponse resume
    ) {
        for (String section : sections) {
            var rules = sectionRules(resume, section);
            int start = document.getParagraphs().size();
            writeSection(document, section, content, language, rules);
            if ("summary".equals(section) || "skills".equals(section)) {
                styleTextBlock(document.getParagraphs(), start, rules);
            }
        }
    }

    private void writeSections(
        XWPFTableCell cell,
        List<String> sections,
        ResumeContentPayload content,
        ExportLanguage language,
        ResumeDetailResponse resume
    ) {
        for (String section : sections) {
            var rules = sectionRules(resume, section);
            int start = cell.getParagraphs().size();
            writeSection(cell, section, content, language, rules);
            if ("summary".equals(section) || "skills".equals(section)) {
                styleTextBlock(cell.getParagraphs(), start, rules);
            }
        }
    }

    private void styleTextBlock(List<XWPFParagraph> paragraphs, int start, WorkLayout rules) {
        if (rules == null || start >= paragraphs.size()) return;
        var alignment = switch (rules.align() == null ? "" : rules.align()) {
            case "center" -> ParagraphAlignment.CENTER;
            case "end" -> ParagraphAlignment.RIGHT;
            case "start" -> ParagraphAlignment.LEFT;
            default -> null;
        };
        if (rules.bodyGap() != null) paragraphs.get(start).setSpacingAfter(rules.bodyGap() * 15);
        if (alignment != null) paragraphs.subList(start, paragraphs.size()).forEach(p -> p.setAlignment(alignment));
    }

    private void writeSection(XWPFDocument document, String section, ResumeContentPayload content, ExportLanguage language, WorkLayout rules) {
        if (content == null) {
            return;
        }
        switch (section) {
            case "education" -> writeEducation(document, content.education(), language, rules);
            case "summary" -> writeSummary(document, content.personalSummary(), language);
            case "workExperience" -> writeWorkExperience(document, content.workExperience(), language, rules);
            case "projectExperience" -> writeProjectExperience(document, content.projectExperience(), language, rules);
            case "skills" -> writeSkills(document, content.skills(), language);
            case "honors" -> writeHonors(document, content.honors(), language, rules);
            case "certificates" -> writeCertificates(document, content.certificates(), language, rules);
            default -> {
            }
        }
    }

    private void writeSection(XWPFTableCell cell, String section, ResumeContentPayload content, ExportLanguage language, WorkLayout rules) {
        if (content == null) {
            return;
        }
        switch (section) {
            case "education" -> writeEducation(cell, content.education(), language, rules);
            case "summary" -> writeSummary(cell, content.personalSummary(), language);
            case "workExperience" -> writeWorkExperience(cell, content.workExperience(), language, rules);
            case "projectExperience" -> writeProjectExperience(cell, content.projectExperience(), language, rules);
            case "skills" -> writeSkills(cell, content.skills(), language);
            case "honors" -> writeHonors(cell, content.honors(), language, rules);
            case "certificates" -> writeCertificates(cell, content.certificates(), language, rules);
            default -> {
            }
        }
    }

    private void writeSummary(XWPFDocument document, String summary, ExportLanguage language) {
        if (isBlank(summary)) {
            return;
        }
        writer.writeSectionTitle(document, language.summaryTitle());
        markdownRenderer.render(document, summary);
    }

    private void writeSummary(XWPFTableCell cell, String summary, ExportLanguage language) {
        if (isBlank(summary)) {
            return;
        }
        writer.writeSectionTitle(cell, language.summaryTitle());
        markdownRenderer.render(cell, summary);
    }

    private void writeEducation(XWPFDocument document, List<EducationItem> education, ExportLanguage language, WorkLayout rules) {
        List<EducationItem> items = safeList(education).stream().filter(this::hasEducationContent).toList();
        if (items.isEmpty()) {
            return;
        }
        writer.writeSectionTitle(document, language.educationTitle());
        boolean first = true;
        for (EducationItem item : items) {
            if (rules == null) {
                writer.writeInlineItemHeader(document, item.school(), joinParts(item.degree(), item.major()), dateRange(item.startDate(), item.endDate()));
            } else {
                writer.writeWorkHeader(document, item.school(), joinParts(item.degree(), item.major()), dateRange(item.startDate(), item.endDate()), rules, first, !isBlank(item.description()));
            }
            first = false;
            markdownRenderer.render(document, item.description());
        }
    }

    private void writeEducation(XWPFTableCell cell, List<EducationItem> education, ExportLanguage language, WorkLayout rules) {
        List<EducationItem> items = safeList(education).stream().filter(this::hasEducationContent).toList();
        if (items.isEmpty()) {
            return;
        }
        writer.writeSectionTitle(cell, language.educationTitle());
        boolean first = true;
        for (EducationItem item : items) {
            if (rules == null) {
                writer.writeInlineItemHeader(cell, item.school(), joinParts(item.degree(), item.major()), dateRange(item.startDate(), item.endDate()));
            } else {
                writer.writeWorkHeader(cell, item.school(), joinParts(item.degree(), item.major()), dateRange(item.startDate(), item.endDate()), rules, first, !isBlank(item.description()));
            }
            first = false;
            markdownRenderer.render(cell, item.description());
        }
    }

    private void writeWorkExperience(XWPFDocument document, List<WorkExperienceItem> workExperience, ExportLanguage language, WorkLayout rules) {
        List<WorkExperienceItem> items = safeList(workExperience).stream().filter(this::hasWorkContent).toList();
        if (items.isEmpty()) {
            return;
        }
        writer.writeSectionTitle(document, language.workExperienceTitle());
        boolean first = true;
        for (WorkExperienceItem item : items) {
            writer.writeWorkHeader(document, item.company(), item.role(), dateRange(item.startDate(), item.endDate()), rules, first, !isBlank(item.description()));
            first = false;
            markdownRenderer.render(document, item.description());
        }
    }

    private void writeWorkExperience(XWPFTableCell cell, List<WorkExperienceItem> workExperience, ExportLanguage language, WorkLayout rules) {
        List<WorkExperienceItem> items = safeList(workExperience).stream().filter(this::hasWorkContent).toList();
        if (items.isEmpty()) {
            return;
        }
        writer.writeSectionTitle(cell, language.workExperienceTitle());
        boolean first = true;
        for (WorkExperienceItem item : items) {
            writer.writeWorkHeader(cell, item.company(), item.role(), dateRange(item.startDate(), item.endDate()), rules, first, !isBlank(item.description()));
            first = false;
            markdownRenderer.render(cell, item.description());
        }
    }

    private void writeProjectExperience(XWPFDocument document, List<ProjectExperienceItem> projectExperience, ExportLanguage language, WorkLayout rules) {
        List<ProjectExperienceItem> items = safeList(projectExperience).stream().filter(this::hasProjectContent).toList();
        if (items.isEmpty()) {
            return;
        }
        writer.writeSectionTitle(document, language.projectExperienceTitle());
        boolean first = true;
        for (ProjectExperienceItem item : items) {
            if (rules == null) {
                writer.writeStackedItemHeader(document, item.name(), item.role(), dateRange(item.startDate(), item.endDate()));
            } else {
                writer.writeWorkHeader(document, item.name(), item.role(), dateRange(item.startDate(), item.endDate()), rules, first, !isBlank(item.description()));
            }
            first = false;
            markdownRenderer.render(document, item.description());
        }
    }

    private void writeProjectExperience(XWPFTableCell cell, List<ProjectExperienceItem> projectExperience, ExportLanguage language, WorkLayout rules) {
        List<ProjectExperienceItem> items = safeList(projectExperience).stream().filter(this::hasProjectContent).toList();
        if (items.isEmpty()) {
            return;
        }
        writer.writeSectionTitle(cell, language.projectExperienceTitle());
        boolean first = true;
        for (ProjectExperienceItem item : items) {
            if (rules == null) {
                writer.writeStackedItemHeader(cell, item.name(), item.role(), dateRange(item.startDate(), item.endDate()));
            } else {
                writer.writeWorkHeader(cell, item.name(), item.role(), dateRange(item.startDate(), item.endDate()), rules, first, !isBlank(item.description()));
            }
            first = false;
            markdownRenderer.render(cell, item.description());
        }
    }

    private void writeSkills(XWPFDocument document, List<SkillItem> skills, ExportLanguage language) {
        List<SkillItem> items = safeList(skills).stream().filter(this::hasSkillContent).toList();
        if (items.isEmpty()) {
            return;
        }
        writer.writeSectionTitle(document, language.skillsTitle());
        writer.writeBodyLine(document, items.stream()
            .map(item -> joinParts(item.name(), item.level()))
            .filter(value -> !isBlank(value))
            .reduce((left, right) -> left + " / " + right)
            .orElse(""));
    }

    private void writeSkills(XWPFTableCell cell, List<SkillItem> skills, ExportLanguage language) {
        List<SkillItem> items = safeList(skills).stream().filter(this::hasSkillContent).toList();
        if (items.isEmpty()) {
            return;
        }
        writer.writeSectionTitle(cell, language.skillsTitle());
        writer.writeBodyLine(cell, items.stream()
            .map(item -> joinParts(item.name(), item.level()))
            .filter(value -> !isBlank(value))
            .reduce((left, right) -> left + " / " + right)
            .orElse(""));
    }

    private void writeHonors(XWPFDocument document, List<HonorItem> honors, ExportLanguage language, WorkLayout rules) {
        List<HonorItem> items = safeList(honors).stream().filter(this::hasHonorContent).toList();
        if (items.isEmpty()) {
            return;
        }
        writer.writeSectionTitle(document, language.honorsTitle());
        boolean first = true;
        for (HonorItem item : items) {
            if (rules == null) {
                writer.writeItemHeader(document, item.title(), item.issuer(), item.awardedAt());
            } else {
                writer.writeWorkHeader(document, item.title(), item.issuer(), item.awardedAt(), rules, first, !isBlank(item.description()));
            }
            first = false;
            markdownRenderer.render(document, item.description());
        }
    }

    private void writeHonors(XWPFTableCell cell, List<HonorItem> honors, ExportLanguage language, WorkLayout rules) {
        List<HonorItem> items = safeList(honors).stream().filter(this::hasHonorContent).toList();
        if (items.isEmpty()) {
            return;
        }
        writer.writeSectionTitle(cell, language.honorsTitle());
        boolean first = true;
        for (HonorItem item : items) {
            if (rules == null) {
                writer.writeItemHeader(cell, item.title(), item.issuer(), item.awardedAt());
            } else {
                writer.writeWorkHeader(cell, item.title(), item.issuer(), item.awardedAt(), rules, first, !isBlank(item.description()));
            }
            first = false;
            markdownRenderer.render(cell, item.description());
        }
    }

    private void writeCertificates(XWPFDocument document, List<CertificateItem> certificates, ExportLanguage language, WorkLayout rules) {
        List<CertificateItem> items = safeList(certificates).stream().filter(this::hasCertificateContent).toList();
        if (items.isEmpty()) {
            return;
        }
        writer.writeSectionTitle(document, language.certificatesTitle());
        boolean first = true;
        for (CertificateItem item : items) {
            if (rules == null) {
                writer.writeItemHeader(document, item.name(), item.issuer(), item.issuedAt());
            } else {
                writer.writeWorkHeader(document, item.name(), item.issuer(), item.issuedAt(), rules, first, !isBlank(item.credentialId()));
            }
            first = false;
            if (!isBlank(item.credentialId())) {
                writer.writeBodyLine(document, language.credentialIdLabel() + item.credentialId().trim());
            }
        }
    }

    private void writeCertificates(XWPFTableCell cell, List<CertificateItem> certificates, ExportLanguage language, WorkLayout rules) {
        List<CertificateItem> items = safeList(certificates).stream().filter(this::hasCertificateContent).toList();
        if (items.isEmpty()) {
            return;
        }
        writer.writeSectionTitle(cell, language.certificatesTitle());
        boolean first = true;
        for (CertificateItem item : items) {
            if (rules == null) {
                writer.writeItemHeader(cell, item.name(), item.issuer(), item.issuedAt());
            } else {
                writer.writeWorkHeader(cell, item.name(), item.issuer(), item.issuedAt(), rules, first, !isBlank(item.credentialId()));
            }
            first = false;
            if (!isBlank(item.credentialId())) {
                writer.writeBodyLine(cell, language.credentialIdLabel() + item.credentialId().trim());
            }
        }
    }

    private List<String> visibleSectionOrder(ResumeLayoutPayload layout) {
        List<String> source = layout == null || layout.sectionOrder() == null ? DEFAULT_SECTION_ORDER : layout.sectionOrder();
        Set<String> hiddenSections = layout == null || layout.hiddenSections() == null ? Set.of() : Set.copyOf(layout.hiddenSections());
        LinkedHashSet<String> ordered = new LinkedHashSet<>();
        for (String section : source) {
            if (DEFAULT_SECTION_ORDER.contains(section)) {
                ordered.add(section);
            }
        }
        ordered.addAll(DEFAULT_SECTION_ORDER);
        return ordered.stream()
            .filter(section -> !hiddenSections.contains(section))
            .toList();
    }

    private List<String> filterSections(List<String> ordered, List<String> allowed) {
        return ordered.stream().filter(allowed::contains).toList();
    }

    private WorkLayout sectionRules(ResumeDetailResponse resume, String section) {
        if ("workExperience".equals(section)) return workRules(resume);
        if (resume == null || resume.layout() == null || resume.layout().sectionRules() == null) return null;
        return resume.layout().sectionRules().get(section);
    }

    private WorkLayout workRules(ResumeDetailResponse resume) {
        WorkLayout rules = resume == null || resume.layout() == null ? null : resume.layout().workExperience();
        if (resolveTemplateLayout(resume) == TemplateLayout.DATE_RAIL && (rules == null || rules.datePosition() == null)) {
            return new WorkLayout("rail", rules == null ? null : rules.bodyGap(), rules == null ? null : rules.entryGap());
        }
        return rules;
    }

    private TemplateLayout resolveTemplateLayout(ResumeDetailResponse resume) {
        String layout = resume == null || resume.resolvedTemplate() == null ? null : resume.resolvedTemplate().layout();
        if (isBlank(layout)) {
            layout = switch (resume == null ? "" : valueOrEmpty(resume.templateKey())) {
                case "north-star" -> "classic";
                case "grid-slate" -> "two-column";
                case "date-rail", "project-case" -> resume.templateKey();
                case "ink-flow" -> "editorial";
                default -> "minimal";
            };
        }
        return TemplateLayout.from(layout);
    }

    private String resolveName(ResumeDetailResponse resume) {
        if (resume != null && resume.content() != null && resume.content().personalInfo() != null
            && !isBlank(resume.content().personalInfo().fullName())) {
            return resume.content().personalInfo().fullName();
        }
        return resume == null ? null : resume.title();
    }

    private ExportLanguage resolveLanguage(String languageTag) {
        String candidate = languageTag == null || languageTag.isBlank()
            ? LocaleContextHolder.getLocale().toLanguageTag()
            : languageTag.trim();
        return candidate.toLowerCase(Locale.ROOT).startsWith("en") ? ExportLanguage.EN : ExportLanguage.ZH;
    }

    private boolean hasEducationContent(EducationItem item) {
        return item != null && hasAny(item.school(), item.degree(), item.major(), item.startDate(), item.endDate(), item.description());
    }

    private boolean hasWorkContent(WorkExperienceItem item) {
        return item != null && hasAny(item.company(), item.role(), item.startDate(), item.endDate(), item.description());
    }

    private boolean hasProjectContent(ProjectExperienceItem item) {
        return item != null && hasAny(item.name(), item.role(), item.startDate(), item.endDate(), item.description());
    }

    private boolean hasSkillContent(SkillItem item) {
        return item != null && hasAny(item.name(), item.level());
    }

    private boolean hasHonorContent(HonorItem item) {
        return item != null && hasAny(item.title(), item.issuer(), item.awardedAt(), item.description());
    }

    private boolean hasCertificateContent(CertificateItem item) {
        return item != null && hasAny(item.name(), item.issuer(), item.issuedAt(), item.credentialId());
    }

    private boolean hasAny(String... values) {
        for (String value : values) {
            if (!isBlank(value)) {
                return true;
            }
        }
        return false;
    }

    private String dateRange(String startDate, String endDate) {
        if (isBlank(startDate)) {
            return valueOrEmpty(endDate);
        }
        if (isBlank(endDate)) {
            return startDate.trim();
        }
        return startDate.trim() + DATE_RANGE_SEPARATOR + endDate.trim();
    }

    private String joinParts(String... parts) {
        return String.join(" · ", Arrays.stream(parts)
            .filter(part -> !isBlank(part))
            .map(String::trim)
            .toList());
    }

    private String formatAge(String age) {
        if (isBlank(age)) {
            return "";
        }
        String trimmed = age.trim();
        try {
            int numericAge = Integer.parseInt(trimmed);
            if (numericAge < 1 || numericAge > 150) {
                return "";
            }
            return numericAge + "岁";
        } catch (NumberFormatException exception) {
            return trimmed;
        }
    }

    private <T> List<T> safeList(List<T> items) {
        return items == null ? List.of() : items;
    }

    private String valueOrEmpty(String value) {
        return value == null ? "" : value;
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private enum HeaderVariant {
        MINIMAL,
        CLASSIC,
        EDITORIAL
    }

    private enum TemplateLayout {
        CLASSIC,
        TWO_COLUMN,
        MINIMAL,
        EDITORIAL, DATE_RAIL, PROJECT_CASE;

        static TemplateLayout from(String layout) {
            return switch (valueOrEmptyStatic(layout).toLowerCase(Locale.ROOT)) {
                case "classic" -> CLASSIC;
                case "two-column" -> TWO_COLUMN;
                case "editorial" -> EDITORIAL;
                case "date-rail" -> DATE_RAIL;
                case "project-case" -> PROJECT_CASE;
                default -> MINIMAL;
            };
        }

        private static String valueOrEmptyStatic(String value) {
            return value == null ? "" : value.trim();
        }
    }

    private enum ExportLanguage {
        ZH(
            "教育经历",
            "个人简介",
            "工作经历",
            "项目经历",
            "技能",
            "荣誉奖项",
            "资格证书",
            "证书编号："
        ),
        EN(
            "Education",
            "Summary",
            "Work experience",
            "Projects",
            "Skills",
            "Honors",
            "Certificates",
            "Credential ID: "
        );

        private final String educationTitle;
        private final String summaryTitle;
        private final String workExperienceTitle;
        private final String projectExperienceTitle;
        private final String skillsTitle;
        private final String honorsTitle;
        private final String certificatesTitle;
        private final String credentialIdLabel;

        ExportLanguage(
            String educationTitle,
            String summaryTitle,
            String workExperienceTitle,
            String projectExperienceTitle,
            String skillsTitle,
            String honorsTitle,
            String certificatesTitle,
            String credentialIdLabel
        ) {
            this.educationTitle = educationTitle;
            this.summaryTitle = summaryTitle;
            this.workExperienceTitle = workExperienceTitle;
            this.projectExperienceTitle = projectExperienceTitle;
            this.skillsTitle = skillsTitle;
            this.honorsTitle = honorsTitle;
            this.certificatesTitle = certificatesTitle;
            this.credentialIdLabel = credentialIdLabel;
        }

        String educationTitle() {
            return educationTitle;
        }

        String summaryTitle() {
            return summaryTitle;
        }

        String workExperienceTitle() {
            return workExperienceTitle;
        }

        String projectExperienceTitle() {
            return projectExperienceTitle;
        }

        String skillsTitle() {
            return skillsTitle;
        }

        String honorsTitle() {
            return honorsTitle;
        }

        String certificatesTitle() {
            return certificatesTitle;
        }

        String credentialIdLabel() {
            return credentialIdLabel;
        }
    }
}
