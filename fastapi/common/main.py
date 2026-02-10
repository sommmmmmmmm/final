import sys
import copy
from pathlib import Path

from dotenv import load_dotenv
from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware

# Resolve component roots and ensure imports work regardless of the working directory.
BASE_DIR = Path(__file__).resolve().parent
USER_APP_DIR = BASE_DIR / "user"
ADMIN_APP_DIR = BASE_DIR / "labelable-admin-fastapi"
for path in (USER_APP_DIR, ADMIN_APP_DIR):
    if str(path) not in sys.path:
        sys.path.insert(0, str(path))

# Load environment variables from both apps without clobbering existing values.
for env_file in (USER_APP_DIR / ".env", ADMIN_APP_DIR / ".env"):
    load_dotenv(env_file, override=False)

# User app (canonical/diagnosis/report) pieces
from canonical_report.api import app as canonical_app
from diagnosis_api.routers.debug_router import router as diagnosis_debug_router
from diagnosis_api.routers.label_jobs_router import router as diagnosis_jobs_router
from diagnosis_api.services.embeddings import get_embedding_service
from report_api.routers.report_router import router as report_router
from settings import get_settings

# Admin app (search/kb) pieces
from app.routers import documents as admin_documents
from app.routers import knowledge_base as admin_kb
from app.routers import search as admin_search
from app.models.schemas import HealthResponse as AdminHealthResponse

MAX_REQUEST_SIZE_BYTES = 104_857_600  # 100 MB

app = FastAPI(
    title="Labelable Common API",
    description="FastAPI service that exposes both Labelable user and admin endpoints.",
    version="1.0.0",
    docs_url="/docs",
    redoc_url="/redoc",
    max_request_size=MAX_REQUEST_SIZE_BYTES,
)

app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)

# Preload shared services initialized by the user app.
_settings = get_settings()
_ = get_embedding_service(_settings.bge_service_url, _settings.bge_service_timeout)

# User-facing endpoints
app.include_router(canonical_app.router)
app.include_router(diagnosis_jobs_router, prefix="/api/v1")
app.include_router(diagnosis_debug_router)
app.include_router(report_router, prefix="/api/v1")

# Admin endpoints
app.include_router(admin_search.router)
app.include_router(admin_documents.router)
app.include_router(admin_kb.router)


@app.get("/", tags=["root"])
def root():
    return {
        "service": "Labelable Common API",
        "version": "1.0.0",
        "components": {
            "labelable_core": {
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
            "labelable_admin": {
                "search": "/api/v1/search/regulations",
                "documents": "/api/v1/documents/{country_code}",
                "knowledge_base": "/api/v1/kb/search/{country_code}",
            },
        },
        "health": {
            "labelable_core": "/health",
            "labelable_admin": "/health/admin",
        },
        "docs": "/docs",
    }


def build_uvicorn_log_config():
    """Create a uvicorn log config that always prints access/application logs with timestamps."""
    from uvicorn.config import LOGGING_CONFIG

    config = copy.deepcopy(LOGGING_CONFIG)
    config["formatters"]["default"]["fmt"] = "%(levelprefix)s %(asctime)s %(message)s"
    config["formatters"]["access"]["fmt"] = "%(levelprefix)s %(asctime)s %(client_addr)s - \"%(request_line)s\" %(status_code)s"
    return config


@app.get("/health/admin", response_model=AdminHealthResponse, tags=["health"])
async def admin_health_check():
    """Health endpoint mirroring the admin FastAPI service."""
    return AdminHealthResponse(
        status="ok",
        services={
            "api": "running",
            "search": "Tavily Search API",
            "embedding": "BGE-M3 (BAAI/bge-m3)",
            "vector_db": "Qdrant",
        },
    )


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
