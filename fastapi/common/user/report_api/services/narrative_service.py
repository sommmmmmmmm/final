"""LLM 기반 서술을 주입하는 서비스."""

import json
import hashlib
from typing import Dict, Any, Tuple

import httpx

from ..models.report import FinalReport, ReportSection
from ..models.label_job import LabelJob
from settings import get_settings


class NarrativeService:
    """LLM 호출로 overall/section narrative를 생성함."""

    # 간단한 인메모리 캐시로 중복 호출을 줄임.
    _cache: Dict[str, Dict[str, Any]] = {}

    @classmethod
    def _should_use_llm(cls) -> bool:
        return bool(get_settings().enable_llm)

    @classmethod
    def _cache_key(cls, report: FinalReport, job: LabelJob) -> str:
        applied_flags = ",".join(
            f"{s.error_id}:{s.user_decision.applied}" for s in report.sections
        )
        base = f"{job.job_id}:{job.updated_at or job.created_at}:{applied_flags}"
        return hashlib.sha256(base.encode("utf-8")).hexdigest()

    @classmethod
    def enrich_report_with_narratives(cls, report: FinalReport, job: LabelJob) -> FinalReport:
        """LLM을 호출해 서술을 채움. 실패 시 보고서를 그대로 반환함."""
        if not cls._should_use_llm():
            print("[Narrative] LLM 비활성 상태라 건너뜀.")
            return report

        settings = get_settings()
        api_key = settings.openai_api_key
        model = settings.openai_llm_model
        base_url = settings.llm_base_url
        if not api_key or not model:
            print("[Narrative] API 키나 모델이 없어 건너뜀.")
            return report

        key = cls._cache_key(report, job)
        if key in cls._cache:
            cached = cls._cache[key]
            print("[Narrative] 캐시된 서술을 사용함.")
            return cls._apply_narratives(report, cached)

        payload = cls._build_prompt_payload(report)
        try:
            response_json = cls._call_llm(payload, api_key, model, base_url)
        except Exception as exc:  # noqa: BLE001
            print(f"[Narrative] LLM 호출 실패: {exc}")
            return report

        if not response_json:
            print("[Narrative] LLM 응답이 비어 있어 건너뜀.")
            return report

        cls._cache[key] = response_json
        print("[Narrative] LLM 서술을 주입함.")
        return cls._apply_narratives(report, response_json)

    @classmethod
    def _apply_narratives(cls, report: FinalReport, data: Dict[str, Any]) -> FinalReport:
        overall = data.get("overall_narrative")
        if overall:
            report.overall_narrative = overall

        section_map: Dict[str, str] = data.get("section_narratives", {}) or {}
        for section in report.sections:
            if section.error_id in section_map:
                section.narrative = section_map[section.error_id]

        return report

    @classmethod
    def _build_prompt_payload(cls, report: FinalReport) -> Dict[str, Any]:
        """LLM에 전달할 최소 데이터만 추림."""
        sections = []
        for s in report.sections:
            entry = {
                "error_id": s.error_id,
                "category": s.category,
                "section": s.section,
                "field_label": s.field_label,
                "status": s.status,
                "severity": s.severity,
                "issue_message": s.issue.get("message"),
                "before_display": s.values.current_translated,
                "after_display": s.values.final_value,
                "regulation_code": s.regulation.code,
                "regulation_guidance": s.regulation.guidance,
            }
            sections.append(entry)

        payload = {
            "metadata": {
                "product_name": report.metadata.product_name,
                "target_country": report.metadata.target_country,
                "label_language": report.metadata.label_language,
                "diagnosed_at": report.metadata.diagnosed_at,
            },
            "summary": {
                "issues_total": report.summary.issues_total,
                "issues_fixed": report.summary.issues_fixed,
                "issues_unfixed": report.summary.issues_unfixed,
                "critical": report.summary.issues_by_severity.critical.total,
                "warning": report.summary.issues_by_severity.warning.total,
                "missing": report.summary.issues_by_severity.missing.total,
            },
            "sections": sections,
        }
        return payload

    @classmethod
    def _call_llm(cls, payload: Dict[str, Any], api_key: str, model: str, base_url: str) -> Dict[str, Any]:
        """LLM 호출. 실패 시 예외를 던짐."""
        system_prompt = (
            "너는 라벨 규제 준수 보고서를 쓰는 보조자다. "
            "입력으로 제공된 값, 상태, 규정 코드만 사용하고, 새로운 수치나 규정은 만들지 말아라. "
            "각 섹션의 status(fixed/unfixed/pass)와 before/after 값을 바꾸지 말아라. "
            "보고서 표나 필드 구성은 변경하지 말고, 서술형 문장만 채워라. "
            "출력은 JSON 문자열로 아래 두 키만 포함해야 한다: "
            "overall_narrative(6~10문장)와 section_narratives(각 error_id별 2~3문장). "
            "한국어로 작성하며, 간결하고 명료하게 서술해라."
        )
        user_prompt = json.dumps(payload, ensure_ascii=False)
        headers = {
            "Authorization": f"Bearer {api_key}",
            "Content-Type": "application/json",
        }
        body = {
            "model": model,
            "messages": [
                {"role": "system", "content": system_prompt},
                {"role": "user", "content": user_prompt},
            ],
            "temperature": 0.2,
            "response_format": {"type": "json_object"},
        }

        with httpx.Client(timeout=15.0) as client:
            resp = client.post(base_url, headers=headers, json=body)
            resp.raise_for_status()
            data = resp.json()

        # OpenAI 포맷 가정: choices[0].message.content
        try:
            content = data["choices"][0]["message"]["content"]
            return json.loads(content)
        except Exception as exc:  # noqa: BLE001
            raise RuntimeError(f"LLM 응답 파싱 실패: {exc}") from exc
