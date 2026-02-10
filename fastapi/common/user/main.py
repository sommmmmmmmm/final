import sys
import copy
from pathlib import Path

from dotenv import load_dotenv
from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware

# Ensure local packages resolve regardless of working directory
BASE_DIR = Path(__file__).resolve().parent
if str(BASE_DIR) not in sys.path:
    sys.path.insert(0, str(BASE_DIR))

from canonical_report.api import app as canonical_app
from diagnosis_api.routers.debug_router import router as diagnosis_debug_router
from diagnosis_api.routers.label_jobs_router import router as diagnosis_jobs_router
from diagnosis_api.services.embeddings import get_embedding_service
from report_api.routers.report_router import router as report_router
from settings import get_settings


load_dotenv(BASE_DIR / ".env")

# Preload shared services that were initialized in the standalone apps.
_settings = get_settings()
_ = get_embedding_service(_settings.bge_service_url, _settings.bge_service_timeout)

app = FastAPI(
    title="Labelable Unified API",
    description=(
        "Unified FastAPI service combining canonical extraction, translation/diagnosis, "
        "and final report generation APIs."
    ),
    version="1.0.0",
)

app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)

# Canonical report endpoints (e.g., /extract, /consistency, /canonical)
app.include_router(canonical_app.router)

# RAG translation/diagnosis endpoints (e.g., /api/v1/label-jobs)
app.include_router(diagnosis_jobs_router, prefix="/api/v1")
app.include_router(diagnosis_debug_router)

# Final report generation endpoints (e.g., /api/v1/label-jobs/{job_id}/report)
app.include_router(report_router, prefix="/api/v1")


@app.get("/", tags=["root"])
def root():
    return {
        "service": "Labelable Unified API",
        "version": "1.0.0",
        "components": {
            "canonical": [
                "POST /extract",
                "POST /consistency",
                "POST /canonical",
                "POST /regulatory-fields",
            ],
            "diagnosis": [
                "POST /api/v1/label-jobs",
                "GET /api/v1/label-jobs/{job_id}/translation",
                "GET /api/v1/label-jobs/{job_id}/diagnosis",
            ],
            "report": [
                "PATCH /api/v1/label-jobs/{job_id}/diagnosis",
                "POST /api/v1/label-jobs/{job_id}/report",
                "GET /api/v1/label-jobs/{job_id}/report/pdf",
            ],
        },
        "docs": "/docs",
        "health": "/health",
    }


def build_uvicorn_log_config():
    """Create a uvicorn log config that always prints access/application logs with timestamps."""
    from uvicorn.config import LOGGING_CONFIG

    config = copy.deepcopy(LOGGING_CONFIG)
    config["formatters"]["default"]["fmt"] = "%(levelprefix)s %(asctime)s %(message)s"
    config["formatters"]["access"]["fmt"] = "%(levelprefix)s %(asctime)s %(client_addr)s - \"%(request_line)s\" %(status_code)s"
    return config


if __name__ == "__main__":
    import uvicorn

    uvicorn.run(
        "main:app",
        host="0.0.0.0",
        port=8000,
        reload=True,
        access_log=True,
        log_config=build_uvicorn_log_config(),
    )
