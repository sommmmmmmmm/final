from typing import Optional, List, Dict, Any
from pydantic import BaseModel, Field
from datetime import datetime


class SourceFile(BaseModel):
    """소스 파일 정보"""
    type: str
    file_name: str
    storage_url: Optional[str] = None


class ReportMetadata(BaseModel):
    """보고서 메타데이터"""
    product_name: str
    internal_product_code: Optional[str] = None
    brand_name: Optional[str] = None
    target_country: str
    label_language: str
    ui_language: str = "ko"
    diagnosed_at: Optional[str] = None
    diagnosis_engine_version: Optional[str] = None
    source_files: List[SourceFile] = Field(default_factory=list)


class SeverityCount(BaseModel):
    """심각도별 카운트"""
    total: int = 0
    fixed: int = 0
    unfixed: int = 0


class IssuesBySeverity(BaseModel):
    """심각도별 이슈 통계"""
    critical: SeverityCount = Field(default_factory=SeverityCount)
    warning: SeverityCount = Field(default_factory=SeverityCount)
    missing: SeverityCount = Field(default_factory=SeverityCount)


class ReportSummary(BaseModel):
    """보고서 요약"""
    total_items: int = 0
    pass_items: int = 0
    warning_items: int = 0
    critical_items: int = 0
    missing_items: int = 0
    issues_total: int = 0
    issues_fixed: int = 0
    issues_unfixed: int = 0
    issues_by_severity: IssuesBySeverity = Field(default_factory=IssuesBySeverity)


class ReportValues(BaseModel):
    """보고서에 포함될 값들"""
    original_korean: Any = None
    current_translated: Any = None
    ai_suggested: Any = None
    final_value: Any = None


class UserDecision(BaseModel):
    """사용자 선택 정보"""
    applied: bool = False
    applied_at: Optional[str] = None
    applied_by: Optional[str] = None


class ReportAction(BaseModel):
    """액션 정보"""
    instruction: str
    current_display: str
    suggested_display: str
    operation: str
    confidence: float


class ReportRegulationSource(BaseModel):
    """규정 소스 정보"""
    file_name: str
    page: Optional[int] = None
    snippet: str
    doc_id: str
    chunk_id: Optional[str] = None


class ReportRegulation(BaseModel):
    """규정 정보"""
    code: str
    guidance: str
    law_excerpt: str
    rationale: str
    sources: List[ReportRegulationSource] = Field(default_factory=list)


class ReportSection(BaseModel):
    """보고서 섹션 (개별 이슈)"""
    error_id: str
    category: str
    section: str
    field_id: str
    field_label: str
    status: str
    severity: str
    values: ReportValues
    issue: Dict[str, Any]
    user_decision: UserDecision
    action: ReportAction
    regulation: ReportRegulation
    narrative: Optional[str] = None


class RegulationIndex(BaseModel):
    """규정별 인덱스"""
    regulation: str
    issue_count: int = 0
    fixed_count: int = 0
    unfixed_count: int = 0
    related_errors: List[str] = Field(default_factory=list)


class FinalReport(BaseModel):
    """최종 보고서 모델"""
    job_id: str
    report_id: str
    generated_at: str
    report_version: str = "1.0"
    metadata: ReportMetadata
    summary: ReportSummary
    sections: List[ReportSection] = Field(default_factory=list)
    regulation_index: List[RegulationIndex] = Field(default_factory=list)
    overall_narrative: Optional[str] = None
