import logging
import sqlite3
from contextlib import asynccontextmanager

from fastapi import FastAPI
from fastapi.responses import JSONResponse

if __package__:
    from . import errors, vpn_service
    from .api import routes
else:
    import errors
    import vpn_service
    from api import routes


logger = logging.getLogger(__name__)


@asynccontextmanager
async def lifespan(app):
    vpn_service.start_vpn()
    try:
        yield
    finally:
        vpn_service.stop_vpn()


app = FastAPI(title="NSU VPN Coordinator", lifespan=lifespan)
app.include_router(routes.router)
app.add_exception_handler(errors.ServiceError, routes.handle_service_error)


@app.exception_handler(sqlite3.Error)
async def database_error(request, error):
    logger.error("Ошибка базы данных", exc_info=(type(error), error, error.__traceback__))
    return JSONResponse(status_code=503, content={"detail": "Database unavailable; retry later"})
