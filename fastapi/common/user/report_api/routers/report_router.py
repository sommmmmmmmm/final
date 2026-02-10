from typing import Any, Dict, List
from io import BytesIO
from datetime import datetime

from fastapi import APIRouter, Depends, HTTPException, status
from fastapi.responses import StreamingResponse

from diagnosis_api.services.job_store import get_job_store, JobStore
from diagnosis_api.models.schemas import LabelJob as DiagnosisStoreJob

from ..models.label_job import LabelJob, AppliedPatchesRequest, Translation
from ..models.diagnosis import (
    Diagnosis,
    DiagnosisSummary,
    DiagnosisResult,
    DiagnosisAction,
    DiagnosisPatch,
    DiagnosisLocation,
    DiagnosisIssue,
    DiagnosisReference,
    DiagnosisSource,
)
from ..models.report import FinalReport
from ..services.report_service import ReportService
from ..services.pdf_service import generate_report_pdf, add_bookmarks

router = APIRouter(prefix="/label-jobs", tags=["Report"])


def _safe_str(value: Any) -> str:
    return "" if value is None else str(value)


def _to_translation(store_job: DiagnosisStoreJob) -> Translation | None:
    """진단 Job의 번역 결과를 보고서용 모델로 변환."""
    translation = store_job.translation
    if not isinstance(translation, dict):
        return None

    fields = translation.get("fields") if isinstance(translation.get("fields"), dict) else translation
    target_country = translation.get("target_country") or translation.get("targetCountry") or store_job.target_country
    translated_at = translation.get("translated_at") or translation.get("translatedAt")

    return Translation(
        fields=fields or {},
        target_country=target_country,
        translated_at=translated_at,
    )


def _to_summary(summary_data: Dict[str, Any] | None) -> DiagnosisSummary:
    """요약 데이터 안전 변환."""
    if not isinstance(summary_data, dict):
        summary_data = {}

    return DiagnosisSummary(
        total_items=summary_data.get("total_items") or summary_data.get("totalItems") or 0,
        pass_items=summary_data.get("pass_items") or summary_data.get("passItems") or 0,
        warning_items=summary_data.get("warning_items") or summary_data.get("warningItems") or 0,
        critical_items=summary_data.get("critical_items") or summary_data.get("criticalItems") or 0,
        missing_items=summary_data.get("missing_items") or summary_data.get("missingItems") or 0,
    )


def _to_sources(reference_data: Dict[str, Any]) -> List[DiagnosisSource]:
    sources_raw = reference_data.get("sources") or []
    sources: List[DiagnosisSource] = []

    for src in sources_raw:
        if not isinstance(src, dict):
            continue
        sources.append(
            DiagnosisSource(
                doc_id=_safe_str(src.get("doc_id") or src.get("docId") or ""),
                file_name=src.get("file_name") or src.get("fileName"),
                page=src.get("page"),
                snippet=src.get("snippet") or "",
                score=float(src.get("score") or 0.0),
                chunk_id=src.get("chunk_id") or src.get("chunkId"),
            )
        )

    return sources


def _to_reference(reference_data: Dict[str, Any]) -> DiagnosisReference:
    return DiagnosisReference(
        regulation=reference_data.get("regulation") or "N/A",
        guidance=reference_data.get("guidance") or "",
        law_excerpt=reference_data.get("law_excerpt") or reference_data.get("lawExcerpt") or "",
        rationale_text=reference_data.get("rationale_text") or reference_data.get("rationaleText") or "",
        sources=_to_sources(reference_data),
    )


def _to_patch(result_data: Dict[str, Any], location: DiagnosisLocation, default_after_display: str) -> DiagnosisPatch:
    patch_data = result_data.get("patch") or {}

    before = patch_data.get("before", location.current_value)
    after = patch_data.get("after", before)
    before_display = patch_data.get("before_display") or patch_data.get("beforeDisplay") or _safe_str(before)
    after_display = patch_data.get("after_display") or patch_data.get("afterDisplay") or default_after_display or _safe_str(after)
    field_path = patch_data.get("field_path") or patch_data.get("fieldPath") or location.field_id or ""
    operation = patch_data.get("operation") or result_data.get("action_type") or "replace"
    confidence = float(patch_data.get("confidence") or result_data.get("confidence") or 0.0)

    return DiagnosisPatch(
        applied=bool(patch_data.get("applied", False)),
        field_path=field_path,
        operation=operation,
        before=before,
        after=after,
        before_display=before_display,
        after_display=after_display,
        confidence=confidence,
    )


def _to_action(result_data: Dict[str, Any], location: DiagnosisLocation, patch: DiagnosisPatch) -> DiagnosisAction:
    action_data = result_data.get("action") or {}

    suggested_display = action_data.get("suggested_display") or action_data.get("suggestedDisplay") or patch.after_display
    confidence = float(action_data.get("confidence") or patch.confidence or 0.0)

    return DiagnosisAction(
        type=action_data.get("type") or result_data.get("action_type") or "replace",
        instruction=action_data.get("instruction") or "",
        current_display=action_data.get("current_display") or action_data.get("currentDisplay") or _safe_str(location.current_value),
        suggested_display=_safe_str(suggested_display),
        confidence=confidence,
    )


def _to_result(result_data: Dict[str, Any]) -> DiagnosisResult:
    location_data = result_data.get("location") or {}
    location = DiagnosisLocation(
        field_id=location_data.get("field_id") or location_data.get("fieldId") or result_data.get("field_id") or "",
        field_label=location_data.get("field_label") or location_data.get("fieldLabel") or result_data.get("field_label") or "",
        section=location_data.get("section") or result_data.get("section") or "N/A",
        current_value=location_data.get("current_value"),
    )

    issue_data = result_data.get("issue") or {}
    issue = DiagnosisIssue(
        type=issue_data.get("type") or result_data.get("issue_type") or "unknown",
        severity=issue_data.get("severity") or result_data.get("severity") or "warning",
        message=issue_data.get("message") or result_data.get("message") or "",
    )

    patch = _to_patch(result_data, location, issue.message)
    action = _to_action(result_data, location, patch)
    reference = _to_reference(result_data.get("reference") or {})

    return DiagnosisResult(
        id=_safe_str(result_data.get("id") or result_data.get("error_id") or result_data.get("errorId") or location.field_id or "unknown"),
        category=result_data.get("category") or "General",
        severity=result_data.get("severity") or issue.severity,
        location=location,
        title=result_data.get("title") or location.field_label or "Issue",
        issue=issue,
        action=action,
        reference=reference,
        patch=patch,
        affected_tags=result_data.get("affected_tags") or [],
    )


def _to_diagnosis(diagnosis_data: Dict[str, Any] | None, target_country: str) -> Diagnosis | None:
    if not isinstance(diagnosis_data, dict):
        return None

    summary = _to_summary(diagnosis_data.get("summary"))
    results_raw = diagnosis_data.get("results") or []
    results = [_to_result(item) for item in results_raw if isinstance(item, dict)]

    return Diagnosis(
        product_name=diagnosis_data.get("product_name") or diagnosis_data.get("productName") or "Unknown",
        target_country=diagnosis_data.get("target_country") or diagnosis_data.get("targetCountry") or target_country,
        label_language=diagnosis_data.get("label_language") or diagnosis_data.get("labelLanguage") or "en",
        ui_language=diagnosis_data.get("ui_language") or diagnosis_data.get("uiLanguage") or "ko",
        summary=summary,
        results=results,
        diagnosed_at=diagnosis_data.get("diagnosed_at") or diagnosis_data.get("diagnosedAt"),
        diagnosis_engine_version=diagnosis_data.get("diagnosis_engine_version") or diagnosis_data.get("diagnosisEngineVersion"),
    )


def _extract_input_original(store_job: DiagnosisStoreJob) -> Dict[str, Any]:
    if isinstance(store_job.input, dict):
        canonical = store_job.input.get("canonical")
        if isinstance(canonical, dict):
            fields = canonical.get("fields")
            if isinstance(fields, dict):
                return fields
        return store_job.input
    return {}


def _to_report_job(store_job: DiagnosisStoreJob) -> LabelJob:
    """Diagnosis JobStore에 있는 데이터를 보고서용 LabelJob으로 변환."""
    translation = _to_translation(store_job)
    diagnosis = _to_diagnosis(store_job.diagnosis, store_job.target_country)

    created_at = store_job.created_at.isoformat() if hasattr(store_job, "created_at") else None
    updated_at = getattr(store_job, "updated_at", None)
    if hasattr(updated_at, "isoformat"):
        updated_at = updated_at.isoformat()

    return LabelJob(
        job_id=store_job.job_id,
        input_original=_extract_input_original(store_job),
        translation=translation,
        diagnosis=diagnosis,
        created_at=created_at,
        updated_at=updated_at,
        status=getattr(store_job, "status", "created") or "created",
    )


def _persist_report_job(store: JobStore, report_job: LabelJob) -> None:
    """보고서용 LabelJob 변경사항을 diagnosis JobStore에 반영."""
    store_job = store.get_job(report_job.job_id)
    if not store_job:
        return

    if report_job.translation:
        store_job.translation = report_job.translation.model_dump()
    if report_job.diagnosis:
        store_job.diagnosis = report_job.diagnosis.model_dump()

    # 내부 저장소는 단순 dict이므로 직접 업데이트
    store._jobs[report_job.job_id] = store_job


def _load_report_job(job_id: str, store: JobStore) -> LabelJob:
    store_job = store.get_job(job_id)
    if not store_job:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail=f"LabelJob with id '{job_id}' not found",
        )
    return _to_report_job(store_job)


@router.patch("/{job_id}/diagnosis", response_model=Diagnosis)
async def update_user_selections(
    job_id: str,
    request: AppliedPatchesRequest,
    store: JobStore = Depends(get_job_store),
) -> Diagnosis:
    """사용자 적용 여부를 반영함."""
    job = _load_report_job(job_id, store)

    if not job.diagnosis:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail=f"No diagnosis found for job '{job_id}'"
        )

    updated_job = ReportService.apply_user_selections(
        job=job,
        applied_patches=request.applied_patches
    )
    _persist_report_job(store, updated_job)

    return updated_job.diagnosis


@router.post("/{job_id}/report", response_model=FinalReport)
async def generate_report(job_id: str, store: JobStore = Depends(get_job_store)) -> FinalReport:
    """JSON 보고서를 생성함."""
    job = _load_report_job(job_id, store)

    if not job.diagnosis:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail=f"No diagnosis found for job '{job_id}'"
        )

    return ReportService.build_report(job)


@router.get(
    "/{job_id}/report/pdf",
    response_class=StreamingResponse,
    responses={
        200: {
            "content": {"application/pdf": {}},
            "description": "PDF report",
        }
    },
)
async def generate_pdf_report(job_id: str, store: JobStore = Depends(get_job_store)) -> StreamingResponse:
    """PDF 보고서를 생성함. (A4, 한글 지원, 북마크 포함)"""
    job = _load_report_job(job_id, store)

    if not job.diagnosis:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail=f"No diagnosis found for job '{job_id}'"
        )

    report = ReportService.build_report(job)
    pdf_bytes = generate_report_pdf(report)

    # 북마크를 추가함. 실패해도 PDF는 반환함.
    try:
        pdf_bytes = add_bookmarks(pdf_bytes, report)
    except Exception as e:  # noqa: BLE001
        print(f"Warning: Failed to add bookmarks: {e}")

    filename = f"label_report_{job_id}.pdf"
    return StreamingResponse(
        content=BytesIO(pdf_bytes),
        media_type="application/pdf",
        headers={"Content-Disposition": f'attachment; filename=\"{filename}\"'},
    )


@router.get("/{job_id}", response_model=LabelJob)
async def get_job(job_id: str, store: JobStore = Depends(get_job_store)) -> LabelJob:
    """LabelJob을 조회함."""
    return _load_report_job(job_id, store)


@router.post("/{job_id}/debug/create", response_model=LabelJob)
async def create_label_job_debug(
    job_id: str,
    job: LabelJob,
    store: JobStore = Depends(get_job_store),
) -> LabelJob:
    """[디버그/QA 전용] LabelJob을 직접 생성함. (path의 job_id 사용)"""
    if job.job_id is None:
        job.job_id = job_id
    elif job.job_id != job_id:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail={
                "message": "job_id mismatch",
                "path_job_id": job_id,
                "body_job_id": job.job_id,
            },
        )

    try:
        store_job = DiagnosisStoreJob(
            job_id=job.job_id,
            target_country=job.translation.target_country if job.translation else "US",
            created_at=datetime.utcnow(),
            status=job.status or "created",
            input={"canonical": {"fields": job.input_original}},
            translation=job.translation.model_dump() if job.translation else None,
            diagnosis=job.diagnosis.model_dump() if job.diagnosis else None,
        )
    except Exception as exc:  # noqa: BLE001
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail={"message": "Invalid debug payload", "error": str(exc)},
        ) from exc

    store._jobs[job_id] = store_job
    return _to_report_job(store_job)


@router.delete("/{job_id}")
async def delete_job(job_id: str, store: JobStore = Depends(get_job_store)) -> Dict[str, str]:
    """[테스트용] LabelJob을 삭제함."""
    if not store.get_job(job_id):
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail=f"LabelJob with id '{job_id}' not found"
        )

    store._jobs.pop(job_id, None)
    return {"message": f"LabelJob '{job_id}' deleted successfully"}
