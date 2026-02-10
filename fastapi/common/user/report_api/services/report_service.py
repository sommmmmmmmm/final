"""보고서 생성 서비스"""

from typing import Dict, Any, List
from datetime import datetime
from collections import defaultdict

from ..models.label_job import LabelJob
from ..models.diagnosis import DiagnosisResult
from ..models.report import (
    FinalReport,
    ReportMetadata,
    ReportSummary,
    ReportSection,
    ReportValues,
    UserDecision,
    ReportAction,
    ReportRegulation,
    ReportRegulationSource,
    RegulationIndex,
    SeverityCount,
    IssuesBySeverity,
    SourceFile,
)
from .narrative_service import NarrativeService


class ReportService:
    """보고서 생성 서비스"""

    @staticmethod
    def apply_user_selections(job: LabelJob, applied_patches: Dict[str, bool]) -> LabelJob:
        """사용자 선택 반영"""
        if not job.diagnosis or not job.diagnosis.results:
            return job

        for result in job.diagnosis.results:
            if result.id in applied_patches:
                result.patch.applied = applied_patches[result.id]

        job.updated_at = datetime.utcnow().isoformat() + "Z"
        return job

    @staticmethod
    def build_report(job: LabelJob) -> FinalReport:
        """최종 보고서 생성"""
        timestamp = datetime.utcnow().strftime("%Y%m%d-%H%M%S")
        report_id = f"RPT-{timestamp}"
        generated_at = datetime.utcnow().isoformat() + "Z"

        metadata = ReportService._build_metadata(job)

        if not job.diagnosis:
            return FinalReport(
                job_id=job.job_id,
                report_id=report_id,
                generated_at=generated_at,
                metadata=metadata,
                summary=ReportSummary(),
                sections=[],
                regulation_index=[],
            )

        sections = ReportService._build_sections(job)
        summary = ReportService._build_summary(job.diagnosis.summary, sections)
        regulation_index = ReportService._build_regulation_index(sections)
        overall_narrative = ReportService._build_overall_narrative(summary, sections)

        report = FinalReport(
            job_id=job.job_id,
            report_id=report_id,
            generated_at=generated_at,
            metadata=metadata,
            summary=summary,
            sections=sections,
            regulation_index=regulation_index,
            overall_narrative=overall_narrative,
        )

        # LLM 기반 서술을 옵션으로 주입함.
        try:
            report = NarrativeService.enrich_report_with_narratives(report, job)
        except Exception as exc:  # noqa: BLE001
            print(f"[Narrative] 주입 실패: {exc}")

        return report

    @staticmethod
    def _build_metadata(job: LabelJob) -> ReportMetadata:
        """메타데이터 구성"""
        diagnosis = job.diagnosis
        product_info = job.input_original.get("product_basic_info", {})

        return ReportMetadata(
            product_name=diagnosis.product_name if diagnosis else "Unknown",
            internal_product_code=product_info.get("internal_product_code"),
            brand_name=product_info.get("brand_name"),
            target_country=diagnosis.target_country if diagnosis else "Unknown",
            label_language=diagnosis.label_language if diagnosis else "en",
            ui_language=diagnosis.ui_language if diagnosis else "ko",
            diagnosed_at=diagnosis.diagnosed_at if diagnosis else None,
            diagnosis_engine_version=diagnosis.diagnosis_engine_version if diagnosis else None,
            source_files=[],
        )

    @staticmethod
    def _build_sections(job: LabelJob) -> List[ReportSection]:
        """보고서 섹션들 생성"""
        sections = []

        if not job.diagnosis or not job.diagnosis.results:
            return sections

        for result in job.diagnosis.results:
            section = ReportService._build_section(job, result)
            sections.append(section)

        return sections

    @staticmethod
    def _build_section(job: LabelJob, result: DiagnosisResult) -> ReportSection:
        """개별 섹션 생성"""
        # 상태 결정: "pass", "fixed", "unfixed"
        status = ReportService._determine_status(result)

        # 값들 구성
        values = ReportService._build_values(job, result)

        # 사용자 선택 정보
        user_decision = UserDecision(
            applied=result.patch.applied,
            applied_at=None,  # 향후 확장 가능
            applied_by=None,
        )

        # 액션 정보
        action = ReportAction(
            instruction=result.action.instruction,
            current_display=result.action.current_display,
            suggested_display=result.action.suggested_display,
            operation=result.patch.operation,
            confidence=result.action.confidence,
        )

        # 규정 정보
        regulation = ReportService._build_regulation(result)

        # 섹션 생성
        section = ReportSection(
            error_id=result.id,
            category=result.category,
            section=result.location.section,
            field_id=result.location.field_id,
            field_label=result.location.field_label,
            status=status,
            severity=result.severity,
            values=values,
            issue={
                "type": result.issue.type,
                "message": result.issue.message,
            },
            user_decision=user_decision,
            action=action,
            regulation=regulation,
        )

        # 서술형 요약 생성
        section.narrative = ReportService._build_section_narrative(section)

        return section

    @staticmethod
    def _determine_status(result: DiagnosisResult) -> str:
        """섹션 상태 결정: pass / fixed / unfixed"""
        if result.severity.lower() in ["info", "pass"]:
            return "pass"
        if result.patch.applied:
            return "fixed"
        return "unfixed"

    @staticmethod
    def _build_values(job: LabelJob, result: DiagnosisResult) -> ReportValues:
        """값들 구성 (원본, 번역, AI 제안, 최종값)"""
        field_id = result.location.field_id
        original_korean = job.input_original.get(field_id)
        current_translated = result.location.current_value
        ai_suggested = result.patch.after
        final_value = result.patch.after if result.patch.applied else result.location.current_value

        return ReportValues(
            original_korean=original_korean,
            current_translated=current_translated,
            ai_suggested=ai_suggested,
            final_value=final_value,
        )

    @staticmethod
    def _build_regulation(result: DiagnosisResult) -> ReportRegulation:
        """규정 정보 구성"""
        sources = [
            ReportRegulationSource(
                file_name=src.file_name,
                page=src.page,
                snippet=src.snippet,
                doc_id=src.doc_id,
                chunk_id=src.chunk_id,
            )
            for src in result.reference.sources
        ]

        return ReportRegulation(
            code=result.reference.regulation,
            guidance=result.reference.guidance,
            law_excerpt=result.reference.law_excerpt,
            rationale=result.reference.rationale_text,
            sources=sources,
        )

    @staticmethod
    def _build_section_narrative(section: ReportSection) -> str:
        """섹션별 서술형 요약 생성"""
        field = section.field_label
        category = section.section
        issue_msg = section.issue.get("message", "이슈 없음")
        severity = section.severity.upper()
        regulation = section.regulation.code
        status = section.status

        line1 = f"{field} 항목({category})에서 '{issue_msg}' 이슈가 발견되었습니다. (심각도: {severity}, 관련 규정: {regulation})"

        if status == "pass":
            line2 = "현재 이 항목은 규제 요구사항을 충족하는 것으로 판단되어 별도의 조치가 필요하지 않습니다."
        elif section.user_decision.applied:
            line2 = "AI가 제안한 수정안을 검토하여 반영하였으며, 해당 이슈는 해결된 상태입니다."
        else:
            line2 = "해당 항목은 아직 사용자에 의해 수정안이 반영되지 않았으므로, 추가적인 검토 및 조치가 필요합니다."

        return f"{line1} {line2}"

    @staticmethod
    def _build_overall_narrative(summary: ReportSummary, sections: List[ReportSection]) -> str:
        """종합 분석 서술형 요약 생성"""
        lines = []

        if summary.issues_total > 0:
            fix_rate = round(summary.issues_fixed / summary.issues_total * 100, 1)
            lines.append(
                f"본 보고서는 총 {summary.issues_total}건의 라벨 규제 관련 이슈를 진단하였으며, "
                f"이 중 {summary.issues_fixed}건({fix_rate}%)은 제안된 수정안 또는 사용자 검토를 통해 반영되었습니다. "
                f"나머지 {summary.issues_unfixed}건은 향후 추가 검토 또는 내부 정책에 따른 판단이 필요합니다."
            )
        else:
            lines.append("본 보고서에서는 규제 준수와 관련된 이슈가 발견되지 않았습니다.")

        crit = summary.issues_by_severity.critical
        if crit.total > 0:
            lines.append(
                f"특히 Critical 등급 이슈 {crit.total}건 중 {crit.fixed}건이 수정되었고 "
                f"{crit.unfixed}건은 미해결 상태로 남아 있어 우선적인 검토가 권장됩니다."
            )

        unfixed_sections = [s for s in sections if s.status == "unfixed"]
        if unfixed_sections:
            critical_unfixed = [s for s in unfixed_sections if s.severity.lower() == "critical"]
            warning_unfixed = [s for s in unfixed_sections if s.severity.lower() == "warning"]

            unfixed_fields = []
            if critical_unfixed:
                unfixed_fields.extend([s.field_label for s in critical_unfixed[:3]])
            if warning_unfixed:
                unfixed_fields.extend([s.field_label for s in warning_unfixed[:3]])

            unfixed_fields = unfixed_fields[:5]
            unfixed_text = ", ".join(unfixed_fields)
            if len(unfixed_sections) > len(unfixed_fields):
                unfixed_text += " 등"

            lines.append(
                f"현재 미해결 상태인 주요 항목은 {unfixed_text}로, "
                "해당 항목에 대한 추가적인 내부 검토 및 이력 관리가 필요합니다."
            )

        regulation_counts = {}
        for s in sections:
            if s.status != "pass":
                reg_code = s.regulation.code
                regulation_counts[reg_code] = regulation_counts.get(reg_code, 0) + 1

        if regulation_counts:
            top_regulation = max(regulation_counts.items(), key=lambda x: x[1])
            if top_regulation[1] >= 2:
                lines.append(
                    f"가장 빈번하게 관련된 규정은 {top_regulation[0]}로, "
                    f"총 {top_regulation[1]}건의 이슈가 해당 규정과 관련되어 있습니다."
                )

        return " ".join(lines)

    @staticmethod
    def _build_summary(diagnosis_summary, sections: List[ReportSection]) -> ReportSummary:
        """요약 정보 생성"""
        total_items = diagnosis_summary.total_items
        pass_items = diagnosis_summary.pass_items
        warning_items = diagnosis_summary.warning_items
        critical_items = diagnosis_summary.critical_items
        missing_items = diagnosis_summary.missing_items

        issues_total = 0
        issues_fixed = 0
        issues_unfixed = 0
        severity_stats = defaultdict(lambda: {"total": 0, "fixed": 0, "unfixed": 0})

        for section in sections:
            if section.status != "pass":
                issues_total += 1
                severity_stats[section.severity]["total"] += 1

                if section.status == "fixed":
                    issues_fixed += 1
                    severity_stats[section.severity]["fixed"] += 1
                else:
                    issues_unfixed += 1
                    severity_stats[section.severity]["unfixed"] += 1

        issues_by_severity = IssuesBySeverity(
            critical=SeverityCount(
                total=severity_stats["critical"]["total"],
                fixed=severity_stats["critical"]["fixed"],
                unfixed=severity_stats["critical"]["unfixed"],
            ),
            warning=SeverityCount(
                total=severity_stats["warning"]["total"],
                fixed=severity_stats["warning"]["fixed"],
                unfixed=severity_stats["warning"]["unfixed"],
            ),
            missing=SeverityCount(
                total=severity_stats["missing"]["total"],
                fixed=severity_stats["missing"]["fixed"],
                unfixed=severity_stats["missing"]["unfixed"],
            ),
        )

        return ReportSummary(
            total_items=total_items,
            pass_items=pass_items,
            warning_items=warning_items,
            critical_items=critical_items,
            missing_items=missing_items,
            issues_total=issues_total,
            issues_fixed=issues_fixed,
            issues_unfixed=issues_unfixed,
            issues_by_severity=issues_by_severity,
        )

    @staticmethod
    def _build_regulation_index(sections: List[ReportSection]) -> List[RegulationIndex]:
        """규정별 인덱스 생성"""
        regulation_map: Dict[str, Dict[str, Any]] = defaultdict(
            lambda: {"issue_count": 0, "fixed_count": 0, "unfixed_count": 0, "related_errors": []}
        )

        for section in sections:
            if section.status == "pass":
                continue

            regulation_code = section.regulation.code
            reg_data = regulation_map[regulation_code]

            reg_data["issue_count"] += 1
            reg_data["related_errors"].append(section.error_id)

            if section.status == "fixed":
                reg_data["fixed_count"] += 1
            else:
                reg_data["unfixed_count"] += 1

        regulation_index = [
            RegulationIndex(
                regulation=reg_code,
                issue_count=data["issue_count"],
                fixed_count=data["fixed_count"],
                unfixed_count=data["unfixed_count"],
                related_errors=data["related_errors"],
            )
            for reg_code, data in regulation_map.items()
        ]

        regulation_index.sort(key=lambda x: x.regulation)
        return regulation_index
