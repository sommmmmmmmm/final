"""PDF 생성 서비스"""

import json
from io import BytesIO
from pathlib import Path
from typing import List, Tuple, Any
from datetime import datetime

from reportlab.lib.pagesizes import A4
from reportlab.lib.units import mm
from reportlab.lib import colors
from reportlab.lib.styles import getSampleStyleSheet, ParagraphStyle
from reportlab.lib.enums import TA_CENTER, TA_LEFT, TA_RIGHT
from reportlab.platypus import (
    SimpleDocTemplate,
    Table,
    TableStyle,
    Paragraph,
    Spacer,
    PageBreak,
    KeepTogether,
)
from reportlab.pdfbase import pdfmetrics
from reportlab.pdfbase.ttfonts import TTFont

from ..models.report import FinalReport, ReportSection

# 한글 폰트 등록 (패키지 경로 및 현재 작업 디렉터리 모두 탐색)
FONT_CANDIDATES = [
    ("SUITE", Path(__file__).resolve().parent.parent / "SUITE-Medium.ttf"),
    ("SUITE", Path("SUITE-Medium.ttf")),
    ("NanumGothic", Path(__file__).resolve().parent.parent / "NanumGothic.ttf"),
    ("NanumGothic", Path("NanumGothic.ttf")),
]

KOREAN_FONT = 'Helvetica'
for font_name, font_path in FONT_CANDIDATES:
    if not font_path.exists():
        continue
    try:
        pdfmetrics.registerFont(TTFont(font_name, str(font_path)))
        KOREAN_FONT = font_name
        break
    except Exception:
        continue


class BookmarkDocTemplate(SimpleDocTemplate):
    """SimpleDocTemplate with bookmark support via afterFlowable."""

    def afterFlowable(self, flowable):
        if hasattr(flowable, "_bookmark_name"):
            self.canv.bookmarkPage(flowable._bookmark_name)
            self.canv.addOutlineEntry(
                flowable._bookmark_title,
                flowable._bookmark_name,
                level=flowable._bookmark_level,
                closed=False,
            )


class PDFReportGenerator:
    """PDF 보고서 생성기"""

    def __init__(self, final_report: FinalReport):
        self.report = final_report
        self.buffer = BytesIO()
        self.story = []
        self.page_width, self.page_height = A4
        self.margin = 20 * mm
        self._init_styles()

    def _attach_bookmark(self, paragraph: Paragraph, title: str, name: str, level: int):
        """Attach bookmark metadata so afterFlowable can add outline."""
        paragraph._bookmark_name = name
        paragraph._bookmark_title = title
        paragraph._bookmark_level = level
        return paragraph

    def _init_styles(self):
        """스타일 초기화"""
        self.styles = getSampleStyleSheet()

        self.styles.add(ParagraphStyle(
            name='CustomTitle',
            parent=self.styles['Heading1'],
            fontName=KOREAN_FONT,
            fontSize=18,
            textColor=colors.HexColor('#1a237e'),
            spaceAfter=12,
            alignment=TA_CENTER,
        ))

        self.styles.add(ParagraphStyle(
            name='CustomHeading',
            parent=self.styles['Heading2'],
            fontName=KOREAN_FONT,
            fontSize=14,
            textColor=colors.HexColor('#283593'),
            spaceAfter=10,
            spaceBefore=12,
        ))

        self.styles.add(ParagraphStyle(
            name='CustomBody',
            parent=self.styles['Normal'],
            fontName=KOREAN_FONT,
            fontSize=10,
            leading=14,
            spaceAfter=6,
        ))

        self.styles.add(ParagraphStyle(
            name='CustomBodySmall',
            parent=self.styles['Normal'],
            fontName=KOREAN_FONT,
            fontSize=9,
            leading=12,
            spaceAfter=4,
        ))

        self.styles.add(ParagraphStyle(
            name='TableHeader',
            parent=self.styles['Normal'],
            fontName=KOREAN_FONT,
            fontSize=9,
            textColor=colors.white,
            alignment=TA_CENTER,
        ))

        self.styles.add(ParagraphStyle(
            name='TableCell',
            parent=self.styles['Normal'],
            fontName=KOREAN_FONT,
            fontSize=8,
            leading=10,
        ))

    def generate(self) -> bytes:
        """PDF 생성"""
        self.doc = BookmarkDocTemplate(
            self.buffer,
            pagesize=A4,
            leftMargin=self.margin,
            rightMargin=self.margin,
            topMargin=self.margin,
            bottomMargin=self.margin,
        )

        self._build_cover_with_summary_page()
        self.story.append(PageBreak())
        self._build_core_page()
        self.story.append(PageBreak())
        self._build_sections_pages()

        self.doc.build(self.story)

        pdf_bytes = self.buffer.getvalue()
        self.buffer.close()
        return pdf_bytes

    def _build_cover_with_summary_page(self):
        """표지 + 전체 요약 페이지"""
        header_style = ParagraphStyle(
            name='HeaderSmall',
            parent=self.styles['Normal'],
            fontName=KOREAN_FONT,
            fontSize=9,
            textColor=colors.HexColor('#666666'),
            alignment=TA_LEFT,
        )
        header_text = "Labelable – 식품 라벨 규제 준수 시스템"
        self.story.append(Paragraph(header_text, header_style))
        self.story.append(Spacer(1, self.page_height * 0.18))

        main_title_style = ParagraphStyle(
            name='MainTitle',
            parent=self.styles['Title'],
            fontName=KOREAN_FONT,
            fontSize=24,
            leading=32,
            textColor=colors.HexColor('#1a237e'),
            alignment=TA_CENTER,
            spaceAfter=12,
        )
        main_title = "식품 라벨 규제 준수 보고서"
        main_para = Paragraph(main_title, main_title_style)
        self._attach_bookmark(main_para, "표지 및 전체 요약", "toc-cover", level=0)
        self.story.append(main_para)
        self.story.append(Spacer(1, 8))

        subtitle_style = ParagraphStyle(
            name='SubtitleInfo',
            parent=self.styles['Normal'],
            fontName=KOREAN_FONT,
            fontSize=11,
            textColor=colors.HexColor('#333333'),
            alignment=TA_CENTER,
            spaceAfter=16,
        )
        metadata = self.report.metadata
        product_name = metadata.product_name or "-"
        target_country = metadata.target_country or "-"
        label_language = metadata.label_language or "-"

        subinfo = f"제품명: <b>{product_name}</b>  /  대상 국가: <b>{target_country}</b>  /  라벨 언어: <b>{label_language}</b>"
        self.story.append(Paragraph(subinfo, subtitle_style))
        self.story.append(Spacer(1, 16))

        meta_rows = [
            ["Job ID", self.report.job_id],
            ["보고서 ID", self.report.report_id],
            ["보고서 생성 일시", self.report.generated_at],
            ["진단 일시", metadata.diagnosed_at or "-"],
            ["진단 엔진 버전", metadata.diagnosis_engine_version or "-"],
        ]

        if metadata.brand_name:
            meta_rows.insert(0, ["브랜드명", metadata.brand_name])
        if metadata.internal_product_code:
            meta_rows.insert(0, ["내부 제품 코드", metadata.internal_product_code])

        meta_data = [["항목", "값"]] + meta_rows

        available_width = self.page_width - 2 * self.margin
        meta_table = Table(
            meta_data,
            colWidths=[available_width * 0.30, available_width * 0.70],
        )
        meta_table.setStyle(TableStyle([
            ('GRID', (0, 0), (-1, -1), 0.25, colors.grey),
            ('BACKGROUND', (0, 0), (-1, 0), colors.HexColor('#e0e0f8')),
            ('VALIGN', (0, 0), (-1, -1), 'MIDDLE'),
            ('FONTNAME', (0, 0), (-1, -1), KOREAN_FONT),
            ('FONTSIZE', (0, 0), (-1, -1), 9),
            ('LEFTPADDING', (0, 0), (-1, -1), 6),
            ('RIGHTPADDING', (0, 0), (-1, -1), 6),
            ('TOPPADDING', (0, 0), (-1, -1), 4),
            ('BOTTOMPADDING', (0, 0), (-1, -1), 4),
        ]))
        self.story.append(meta_table)
        self.story.append(Spacer(1, 20))

        summary_heading_style = ParagraphStyle(
            name='SummaryHeading',
            parent=self.styles['Heading2'],
            fontName=KOREAN_FONT,
            fontSize=14,
            textColor=colors.HexColor('#283593'),
            spaceAfter=8,
        )
        self.story.append(Paragraph("전체 요약", summary_heading_style))
        self.story.append(Spacer(1, 6))

        s = self.report.summary
        summary_data = [
            ["구분", "값"],
            ["전체 항목 수", f"{s.total_items}개"],
            ["통과 항목", f"{s.pass_items}개"],
            ["경고 항목", f"{s.warning_items}개"],
            ["위험/중대 이슈", f"{s.critical_items}개"],
            ["누락 항목", f"{s.missing_items}개"],
            ["", ""],
            ["전체 이슈 수", f"{s.issues_total}건"],
            ["수정된 이슈", f"{s.issues_fixed}건"],
            ["미수정 이슈", f"{s.issues_unfixed}건"],
        ]

        summary_table = Table(
            summary_data,
            colWidths=[available_width * 0.40, available_width * 0.60],
        )
        summary_table.setStyle(TableStyle([
            ('GRID', (0, 0), (-1, -1), 0.25, colors.grey),
            ('BACKGROUND', (0, 0), (-1, 0), colors.HexColor('#f0f0ff')),
            ('BACKGROUND', (0, 6), (-1, 6), colors.HexColor('#f8f8f8')),
            ('VALIGN', (0, 0), (-1, -1), 'MIDDLE'),
            ('FONTNAME', (0, 0), (-1, -1), KOREAN_FONT),
            ('FONTSIZE', (0, 0), (-1, -1), 9),
            ('LEFTPADDING', (0, 0), (-1, -1), 6),
            ('RIGHTPADDING', (0, 0), (-1, -1), 6),
            ('TOPPADDING', (0, 0), (-1, -1), 4),
            ('BOTTOMPADDING', (0, 0), (-1, -1), 4),
        ]))
        self.story.append(summary_table)
        self.story.append(Spacer(1, 20))

    def _build_cover_page(self):
        """표지 페이지 생성"""
        # 제목
        title = Paragraph(
            "식품 라벨 규제 준수 보고서",
            self.styles['CustomTitle']
        )
        self.story.append(title)
        self.story.append(Spacer(1, 20))

        # 메타데이터 테이블
        metadata = self.report.metadata
        data = [
            ["항목", "내용"],
            ["제품명", metadata.product_name or "N/A"],
            ["브랜드명", metadata.brand_name or "N/A"],
            ["내부 제품 코드", metadata.internal_product_code or "N/A"],
            ["대상 국가", metadata.target_country],
            ["라벨 언어", metadata.label_language],
            ["보고서 생성 일시", self.report.generated_at],
            ["진단 시각", metadata.diagnosed_at or "N/A"],
            ["진단 엔진 버전", metadata.diagnosis_engine_version or "N/A"],
            ["보고서 ID", self.report.report_id],
            ["작업 ID", self.report.job_id],
        ]

        table = Table(data, colWidths=[80*mm, 90*mm])
        table.setStyle(TableStyle([
            ('BACKGROUND', (0, 0), (-1, 0), colors.HexColor('#3949ab')),
            ('TEXTCOLOR', (0, 0), (-1, 0), colors.white),
            ('ALIGN', (0, 0), (-1, -1), 'LEFT'),
            ('FONTNAME', (0, 0), (-1, 0), KOREAN_FONT),
            ('FONTSIZE', (0, 0), (-1, 0), 10),
            ('FONTNAME', (0, 1), (-1, -1), KOREAN_FONT),
            ('FONTSIZE', (0, 1), (-1, -1), 9),
            ('BOTTOMPADDING', (0, 0), (-1, 0), 12),
            ('BACKGROUND', (0, 1), (0, -1), colors.HexColor('#e8eaf6')),
            ('GRID', (0, 0), (-1, -1), 0.5, colors.grey),
            ('VALIGN', (0, 0), (-1, -1), 'MIDDLE'),
            ('LEFTPADDING', (0, 0), (-1, -1), 8),
            ('RIGHTPADDING', (0, 0), (-1, -1), 8),
            ('TOPPADDING', (0, 1), (-1, -1), 6),
            ('BOTTOMPADDING', (0, 1), (-1, -1), 6),
        ]))

        self.story.append(table)

    def _build_summary_page(self):
        """요약 페이지 생성"""
        # 제목
        heading = Paragraph("1. 전체 요약", self.styles['CustomHeading'])
        self.story.append(heading)
        self.story.append(Spacer(1, 10))

        summary = self.report.summary

        # 요약 텍스트
        summary_text = f"""
        본 보고서는 총 <b>{summary.total_items}개</b> 항목을 검토하였으며,
        <b>통과 {summary.pass_items}개</b>,
        <b>경고 {summary.warning_items}개</b>,
        <b>위험 {summary.critical_items}개</b>,
        <b>누락 {summary.missing_items}개</b>로 구성되어 있습니다.
        """
        para = Paragraph(summary_text, self.styles['CustomBody'])
        self.story.append(para)
        self.story.append(Spacer(1, 10))

        # 이슈 통계 테이블
        data = [
            ["구분", "전체", "수정됨", "미수정"],
            ["전체 이슈", str(summary.issues_total), str(summary.issues_fixed), str(summary.issues_unfixed)],
        ]

        # 심각도별 통계
        for severity_name, severity_label in [("critical", "위험(Critical)"), ("warning", "경고(Warning)"), ("missing", "누락(Missing)")]:
            severity_data = getattr(summary.issues_by_severity, severity_name)
            if severity_data.total > 0:
                data.append([
                    severity_label,
                    str(severity_data.total),
                    str(severity_data.fixed),
                    str(severity_data.unfixed)
                ])

        table = Table(data, colWidths=[60*mm, 35*mm, 35*mm, 35*mm])
        table.setStyle(TableStyle([
            ('BACKGROUND', (0, 0), (-1, 0), colors.HexColor('#3949ab')),
            ('TEXTCOLOR', (0, 0), (-1, 0), colors.white),
            ('ALIGN', (0, 0), (-1, -1), 'CENTER'),
            ('FONTNAME', (0, 0), (-1, -1), KOREAN_FONT),
            ('FONTSIZE', (0, 0), (-1, 0), 10),
            ('FONTSIZE', (0, 1), (-1, -1), 9),
            ('BOTTOMPADDING', (0, 0), (-1, 0), 12),
            ('BACKGROUND', (0, 1), (0, -1), colors.HexColor('#e8eaf6')),
            ('GRID', (0, 0), (-1, -1), 0.5, colors.grey),
            ('VALIGN', (0, 0), (-1, -1), 'MIDDLE'),
            ('TOPPADDING', (0, 1), (-1, -1), 6),
            ('BOTTOMPADDING', (0, 1), (-1, -1), 6),
        ]))

        self.story.append(table)

    def _build_core_page(self):
        """핵심 요약 페이지"""
        heading = Paragraph("1. 핵심 요약", self.styles['CustomHeading'])
        self._attach_bookmark(heading, "1. 핵심 요약", "toc-core", level=0)
        self.story.append(heading)
        self.story.append(Spacer(1, 10))

        self._build_value_changes_table()
        self.story.append(Spacer(1, 15))

        self._build_diagnosis_summary_table()
        self.story.append(Spacer(1, 15))

        self._build_narrative_summary()

    def _build_value_changes_table(self):
        """값 변경 요약 표"""
        sub_heading = Paragraph("1.1 값 변경 요약", self.styles['CustomBody'])
        self.story.append(sub_heading)
        self.story.append(Spacer(1, 6))

        changed_sections = [
            s for s in self.report.sections
            if s.status == "fixed" or
               self._value_to_str(s.values.current_translated) != self._value_to_str(s.values.final_value)
        ]

        if not changed_sections:
            para = Paragraph("값 변경 사항이 없습니다.", self.styles['CustomBodySmall'])
            self.story.append(para)
            return

        data = [
            [
                Paragraph("<b>Before (기존 값)</b>", self.styles['TableHeader']),
                Paragraph("<b>After (최종 값)</b>", self.styles['TableHeader']),
                Paragraph("<b>Tag / Field</b>", self.styles['TableHeader'])
            ]
        ]

        for section in changed_sections:
            before = self._summarize_value(section.values.current_translated, max_len=50)
            after = self._summarize_value(section.values.final_value, max_len=50)
            tag_field = f"{section.field_label}<br/>({section.section})"

            data.append([
                Paragraph(before, self.styles['TableCell']),
                Paragraph(after, self.styles['TableCell']),
                Paragraph(tag_field, self.styles['TableCell'])
            ])

        available_width = self.page_width - 2 * self.margin
        table = Table(data, colWidths=[
            available_width * 0.35,
            available_width * 0.35,
            available_width * 0.30,
        ])

        table.setStyle(TableStyle([
            ('BACKGROUND', (0, 0), (-1, 0), colors.HexColor('#3949ab')),
            ('ALIGN', (0, 0), (-1, 0), 'CENTER'),
            ('ALIGN', (0, 1), (-1, -1), 'LEFT'),
            ('VALIGN', (0, 0), (-1, -1), 'TOP'),
            ('FONTNAME', (0, 0), (-1, -1), KOREAN_FONT),
            ('FONTSIZE', (0, 0), (-1, -1), 8),
            ('GRID', (0, 0), (-1, -1), 0.5, colors.grey),
            ('TOPPADDING', (0, 1), (-1, -1), 4),
            ('BOTTOMPADDING', (0, 1), (-1, -1), 4),
            ('LEFTPADDING', (0, 0), (-1, -1), 4),
            ('RIGHTPADDING', (0, 0), (-1, -1), 4),
        ]))

        self.story.append(table)

    def _build_diagnosis_summary_table(self):
        """진단 + 사용자 결정 요약 표"""
        sub_heading = Paragraph("1.2 진단 및 사용자 결정 요약", self.styles['CustomBody'])
        self.story.append(sub_heading)
        self.story.append(Spacer(1, 6))

        issue_sections = [s for s in self.report.sections if s.severity.lower() not in ["pass", "info"]]

        if not issue_sections:
            para = Paragraph("진단 이슈가 없습니다.", self.styles['CustomBodySmall'])
            self.story.append(para)
            return

        data = [
            [
                Paragraph("<b>Error ID</b>", self.styles['TableHeader']),
                Paragraph("<b>Field</b>", self.styles['TableHeader']),
                Paragraph("<b>Severity</b>", self.styles['TableHeader']),
                Paragraph("<b>Issue Type</b>", self.styles['TableHeader']),
                Paragraph("<b>Status</b>", self.styles['TableHeader']),
                Paragraph("<b>User Decision</b>", self.styles['TableHeader'])
            ]
        ]

        for section in issue_sections:
            field_str = f"{section.field_label}<br/>({section.section})"
            user_decision = "적용" if section.user_decision.applied else "미적용"
            issue_type = section.issue.get("type", "N/A")

            data.append([
                Paragraph(section.error_id, self.styles['TableCell']),
                Paragraph(field_str, self.styles['TableCell']),
                Paragraph(section.severity.upper(), self.styles['TableCell']),
                Paragraph(issue_type, self.styles['TableCell']),
                Paragraph(section.status.upper(), self.styles['TableCell']),
                Paragraph(user_decision, self.styles['TableCell'])
            ])

        available_width = self.page_width - 2 * self.margin
        table = Table(data, colWidths=[
            available_width * 0.15,
            available_width * 0.25,
            available_width * 0.15,
            available_width * 0.15,
            available_width * 0.15,
            available_width * 0.15,
        ])

        table.setStyle(TableStyle([
            ('BACKGROUND', (0, 0), (-1, 0), colors.HexColor('#3949ab')),
            ('ALIGN', (0, 0), (-1, 0), 'CENTER'),
            ('ALIGN', (0, 1), (-1, -1), 'CENTER'),
            ('VALIGN', (0, 0), (-1, -1), 'TOP'),
            ('FONTNAME', (0, 0), (-1, -1), KOREAN_FONT),
            ('FONTSIZE', (0, 0), (-1, -1), 7),
            ('GRID', (0, 0), (-1, -1), 0.5, colors.grey),
            ('TOPPADDING', (0, 1), (-1, -1), 4),
            ('BOTTOMPADDING', (0, 1), (-1, -1), 4),
            ('LEFTPADDING', (0, 0), (-1, -1), 3),
            ('RIGHTPADDING', (0, 0), (-1, -1), 3),
        ]))

        self.story.append(table)

    def _build_narrative_summary(self):
        """서술형 요약"""
        sub_heading = Paragraph("1.3 종합 분석", self.styles['CustomBody'])
        self.story.append(sub_heading)
        self.story.append(Spacer(1, 6))

        if self.report.overall_narrative:
            narrative_text = self.report.overall_narrative
            para = Paragraph(narrative_text, self.styles['CustomBody'])
            self.story.append(para)
        else:
            summary = self.report.summary

            if summary.issues_total > 0:
                fix_rate = round(summary.issues_fixed / summary.issues_total * 100, 1)
            else:
                fix_rate = 0

            para1 = f"""
            본 보고서는 총 <b>{summary.issues_total}건</b>의 라벨 규제 관련 이슈를 진단하였으며,
            이 중 <b>{summary.issues_fixed}건({fix_rate}%)</b>은 제안된 수정안 또는 사용자 검토를 통해 반영되었습니다.
            나머지 <b>{summary.issues_unfixed}건</b>은 향후 추가 검토 또는 내부 정책에 따른 판단이 필요합니다.
            """
            self.story.append(Paragraph(para1, self.styles['CustomBody']))

            crit = summary.issues_by_severity.critical
            if crit.total > 0:
                para2 = f"""
                특히 <b>Critical 등급 이슈 {crit.total}건</b> 중 <b>{crit.fixed}건</b>이 수정되었고
                <b>{crit.unfixed}건</b>은 미해결 상태로 남아 있어 우선적인 검토가 권장됩니다.
                """
                self.story.append(Paragraph(para2, self.styles['CustomBody']))

            unfixed_sections = [s for s in self.report.sections if s.status == "unfixed"]
            if unfixed_sections:
                unfixed_fields = ", ".join([s.field_label for s in unfixed_sections[:5]])
                if len(unfixed_sections) > 5:
                    unfixed_fields += " 등"

                para3 = f"""
                현재 미해결 상태인 주요 항목은 <b>{unfixed_fields}</b>로,
                해당 항목에 대한 추가적인 내부 검토 및 이력 관리가 필요합니다.
                """
                self.story.append(Paragraph(para3, self.styles['CustomBody']))

    def _build_sections_pages(self):
        """섹션별 상세 페이지"""
        heading = Paragraph("2. 상세 진단 결과", self.styles['CustomHeading'])
        self._attach_bookmark(heading, "2. 상세 진단 결과", "toc-sections", level=0)
        self.story.append(heading)
        self.story.append(Spacer(1, 10))

        for idx, section in enumerate(self.report.sections, 1):
            self._build_section_detail(idx, section)

            # 마지막 섹션이 아니면 구분선 추가
            if idx < len(self.report.sections):
                self.story.append(Spacer(1, 10))
                # 구분선
                line_data = [["" for _ in range(1)]]
                line_table = Table(line_data, colWidths=[165*mm])
                line_table.setStyle(TableStyle([
                    ('LINEABOVE', (0, 0), (-1, 0), 1, colors.grey),
                ]))
                self.story.append(line_table)
                self.story.append(Spacer(1, 10))

    def _build_section_detail(self, idx: int, section: ReportSection):
        """개별 섹션 상세"""
        title = f"2.{idx} [{section.error_id}] {section.field_label}"
        para = Paragraph(f"<b>{title}</b>", self.styles['CustomBody'])
        self._attach_bookmark(para, title, f"section-{idx}", level=1)
        self.story.append(para)
        self.story.append(Spacer(1, 6))

        if section.narrative:
            narrative_para = Paragraph(
                f"<b>진단 요약:</b> {section.narrative}",
                self.styles['CustomBodySmall']
            )
            self.story.append(narrative_para)
            self.story.append(Spacer(1, 8))

        info_data = [
            [
                Paragraph("<b>항목</b>", self.styles['TableCell']),
                Paragraph("<b>내용</b>", self.styles['TableCell'])
            ],
            [
                Paragraph("섹션", self.styles['TableCell']),
                Paragraph(section.section or "N/A", self.styles['TableCell'])
            ],
            [
                Paragraph("Field ID", self.styles['TableCell']),
                Paragraph(section.field_id or "N/A", self.styles['TableCell'])
            ],
            [
                Paragraph("심각도", self.styles['TableCell']),
                Paragraph(section.severity.upper(), self.styles['TableCell'])
            ],
            [
                Paragraph("상태", self.styles['TableCell']),
                Paragraph(section.status.upper(), self.styles['TableCell'])
            ],
            [
                Paragraph("이슈 타입", self.styles['TableCell']),
                Paragraph(section.issue.get("type", "N/A"), self.styles['TableCell'])
            ],
            [
                Paragraph("사용자 결정", self.styles['TableCell']),
                Paragraph("적용" if section.user_decision.applied else "미적용", self.styles['TableCell'])
            ],
        ]

        available_width = self.page_width - 2 * self.margin
        info_table = Table(info_data, colWidths=[
            available_width * 0.25,
            available_width * 0.75,
        ])
        info_table.setStyle(TableStyle([
            ('BACKGROUND', (0, 0), (-1, 0), colors.HexColor('#e8eaf6')),
            ('BACKGROUND', (0, 1), (0, -1), colors.HexColor('#f5f5f5')),
            ('ALIGN', (0, 0), (-1, -1), 'LEFT'),
            ('FONTNAME', (0, 0), (-1, -1), KOREAN_FONT),
            ('FONTSIZE', (0, 0), (-1, -1), 8),
            ('GRID', (0, 0), (-1, -1), 0.5, colors.grey),
            ('VALIGN', (0, 0), (-1, -1), 'TOP'),
            ('TOPPADDING', (0, 0), (-1, -1), 4),
            ('BOTTOMPADDING', (0, 0), (-1, -1), 4),
            ('LEFTPADDING', (0, 0), (-1, -1), 4),
            ('RIGHTPADDING', (0, 0), (-1, -1), 4),
        ]))
        self.story.append(info_table)
        self.story.append(Spacer(1, 6))

        issue_msg = section.issue.get("message", "")
        if issue_msg:
            para = Paragraph(f"<b>이슈:</b> {issue_msg}", self.styles['CustomBodySmall'])
            self.story.append(para)
            self.story.append(Spacer(1, 4))

        values_data = [
            [
                Paragraph("<b>구분</b>", self.styles['TableCell']),
                Paragraph("<b>값</b>", self.styles['TableCell'])
            ],
            [
                Paragraph("원본 (한글)", self.styles['TableCell']),
                Paragraph(self._format_value_full(section.values.original_korean), self.styles['TableCell'])
            ],
            [
                Paragraph("현재 번역", self.styles['TableCell']),
                Paragraph(self._format_value_full(section.values.current_translated), self.styles['TableCell'])
            ],
            [
                Paragraph("AI 제안", self.styles['TableCell']),
                Paragraph(self._format_value_full(section.values.ai_suggested), self.styles['TableCell'])
            ],
            [
                Paragraph("최종 값", self.styles['TableCell']),
                Paragraph(self._format_value_full(section.values.final_value), self.styles['TableCell'])
            ],
        ]

        available_width = self.page_width - 2 * self.margin
        values_table = Table(values_data, colWidths=[
            available_width * 0.20,
            available_width * 0.80,
        ])

        values_table.setStyle(TableStyle([
            ('BACKGROUND', (0, 0), (-1, 0), colors.HexColor('#e8eaf6')),
            ('BACKGROUND', (0, 1), (0, -1), colors.HexColor('#f5f5f5')),
            ('ALIGN', (0, 0), (-1, -1), 'LEFT'),
            ('FONTNAME', (0, 0), (-1, -1), KOREAN_FONT),
            ('FONTSIZE', (0, 0), (-1, -1), 8),
            ('GRID', (0, 0), (-1, -1), 0.5, colors.grey),
            ('VALIGN', (0, 0), (-1, -1), 'TOP'),
            ('TOPPADDING', (0, 0), (-1, -1), 4),
            ('BOTTOMPADDING', (0, 0), (-1, -1), 4),
            ('LEFTPADDING', (0, 0), (-1, -1), 4),
            ('RIGHTPADDING', (0, 0), (-1, -1), 4),
        ]))
        self.story.append(values_table)
        self.story.append(Spacer(1, 6))

        reg = section.regulation
        reg_data = [
            [
                Paragraph("<b>항목</b>", self.styles['TableCell']),
                Paragraph("<b>내용</b>", self.styles['TableCell'])
            ],
            [
                Paragraph("규정 코드", self.styles['TableCell']),
                Paragraph(reg.code or "N/A", self.styles['TableCell'])
            ],
            [
                Paragraph("가이드라인", self.styles['TableCell']),
                Paragraph(reg.guidance or "N/A", self.styles['TableCell'])
            ],
            [
                Paragraph("법령 발췌", self.styles['TableCell']),
                Paragraph(reg.law_excerpt or "N/A", self.styles['TableCell'])
            ],
            [
                Paragraph("근거", self.styles['TableCell']),
                Paragraph(reg.rationale or "N/A", self.styles['TableCell'])
            ],
        ]

        reg_table = Table(reg_data, colWidths=[
            available_width * 0.20,
            available_width * 0.80,
        ])

        reg_table.setStyle(TableStyle([
            ('BACKGROUND', (0, 0), (-1, 0), colors.HexColor('#e8eaf6')),
            ('BACKGROUND', (0, 1), (0, -1), colors.HexColor('#f5f5f5')),
            ('ALIGN', (0, 0), (-1, -1), 'LEFT'),
            ('FONTNAME', (0, 0), (-1, -1), KOREAN_FONT),
            ('FONTSIZE', (0, 0), (-1, -1), 8),
            ('GRID', (0, 0), (-1, -1), 0.5, colors.grey),
            ('VALIGN', (0, 0), (-1, -1), 'TOP'),
            ('TOPPADDING', (0, 0), (-1, -1), 4),
            ('BOTTOMPADDING', (0, 0), (-1, -1), 4),
            ('LEFTPADDING', (0, 0), (-1, -1), 4),
            ('RIGHTPADDING', (0, 0), (-1, -1), 4),
        ]))
        self.story.append(reg_table)

    def _value_to_str(self, value: Any) -> str:
        """값을 문자열로 변환"""
        if value is None:
            return "N/A"
        if isinstance(value, (dict, list)):
            return json.dumps(value, ensure_ascii=False)
        return str(value)

    def _truncate_value(self, value: Any, max_length: int = 100) -> str:
        """값을 문자열로 변환하고 길이 제한"""
        str_value = self._value_to_str(value)
        if len(str_value) > max_length:
            return str_value[:max_length] + "..."
        return str_value

    def _summarize_value(self, value: Any, max_len: int = 60) -> str:
        """값 요약 (Dict/List/긴 문자열 처리)"""
        if value is None or value == "":
            return "비어 있음"

        if isinstance(value, dict):
            if not value:
                return "비어 있음"
            keys = list(value.keys())
            if len(keys) == 1:
                key = keys[0]
                val = value[key]
                val_str = str(val) if not isinstance(val, (dict, list)) else "..."
                if len(val_str) > 30:
                    val_str = val_str[:30] + "..."
                return f"{{{key}: {val_str}}}"
            else:
                preview_keys = ", ".join(keys[:2])
                more = "" if len(keys) <= 2 else f" 외 {len(keys) - 2}개"
                return f"{{{preview_keys}{more}}}"

        if isinstance(value, list):
            if not value:
                return "비어 있음"
            return f"[항목 {len(value)}개]"

        text = str(value)
        if len(text) <= max_len:
            return text
        else:
            return text[:max_len] + "..."

    def _format_value_full(self, value: Any) -> str:
        """full 값을 사람이 읽기 좋은 형식으로 변환"""
        if value is None:
            return "비어 있음"

        if isinstance(value, (dict, list)):
            if not value:
                return "비어 있음"
            try:
                return json.dumps(value, ensure_ascii=False, indent=2)
            except Exception:
                return str(value)

        text = str(value)
        return text if text else "비어 있음"


def generate_report_pdf(final_report: FinalReport) -> bytes:
    """PDF 보고서 생성"""
    generator = PDFReportGenerator(final_report)
    return generator.generate()


def add_bookmarks(pdf_bytes: bytes, final_report: FinalReport) -> bytes:
    """PDF 북마크 추가"""
    try:
        import fitz
    except ImportError:
        return pdf_bytes

    doc = fitz.open(stream=pdf_bytes, filetype="pdf")

    try:
        # 이미 ReportLab에서 outline을 생성했다면 그대로 반환
        if doc.get_toc():
            doc.close()
            return pdf_bytes

        # ReportLab 북마크 생성에 실패한 경우만 최소한의 TOC를 추가
        toc = [[1, "표지 및 전체 요약", 1]]
        toc.append([1, "1. 핵심 요약", min(2, doc.page_count)])
        toc.append([1, "2. 상세 진단 결과", min(3, doc.page_count)])
        for idx, section in enumerate(final_report.sections, 1):
            page_num = min(3 + (idx - 1), doc.page_count)
            toc.append([2, f"2.{idx} [{section.error_id}] {section.field_label}", page_num])

        doc.set_toc(toc)

        output = BytesIO()
        doc.save(output)
        doc.close()
        return output.getvalue()
    except Exception as e:
        doc.close()
        return pdf_bytes
