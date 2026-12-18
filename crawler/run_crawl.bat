@echo off
rem Run the crawler, daily log goes to crawler\logs\crawl_YYYY-MM-DD.log
rem Extra args are passed to scrapy, e.g.: run_crawl.bat -s CLOSESPIDER_ITEMCOUNT=30
rem Keep this file ASCII only: cmd misreads UTF-8 comments and breaks the commands.
setlocal
cd /d "%~dp0"
if not exist logs mkdir logs
for /f %%d in ('powershell -NoProfile -Command "Get-Date -Format yyyy-MM-dd"') do set TODAY=%%d
rem CLOSESPIDER_TIMEOUT=14400: stop after 4 hours so a scheduled run cannot go on forever
".venv\Scripts\scrapy.exe" crawl hust_spider -s CLOSESPIDER_TIMEOUT=14400 -s LOG_FILE="logs\crawl_%TODAY%.log" %*
exit /b %ERRORLEVEL%
