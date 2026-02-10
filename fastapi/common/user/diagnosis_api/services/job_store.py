"""
In-memory Job Store - 라벨 처리 Job 저장
"""
from datetime import datetime
from diagnosis_api.models.schemas import LabelJob


class JobStore:
    """간단한 in-memory job 저장소"""

    def __init__(self):
        self._jobs: dict[str, LabelJob] = {}
        self._counter = 0

    def create_job(
        self,
        target_country: str,
        input_data: dict,
        translation: dict,
        diagnosis: dict,
    ) -> LabelJob:
        """새 Job 생성"""
        self._counter += 1
        job_id = f"lbl_{datetime.now().strftime('%Y%m%d')}_{self._counter:04d}"

        job = LabelJob(
            job_id=job_id,
            target_country=target_country,
            created_at=datetime.now(),
            status="DONE",
            input=input_data,
            translation=translation,
            diagnosis=diagnosis,
        )

        self._jobs[job_id] = job
        return job

    def get_job(self, job_id: str) -> LabelJob | None:
        """Job 조회"""
        return self._jobs.get(job_id)

    def get_all_jobs(self) -> list[LabelJob]:
        """모든 Job 조회"""
        return list(self._jobs.values())


# 전역 싱글톤
_job_store = JobStore()


def get_job_store() -> JobStore:
    """JobStore 싱글톤 반환"""
    return _job_store
