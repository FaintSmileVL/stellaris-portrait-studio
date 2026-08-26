@echo off
chcp 65001 >nul
rem Кнопка стенда: собирает текущий код и поднимает интерфейс в браузере.
rem Порт можно назвать первым аргументом (stand.bat 8800), иначе система даст свободный.
rem Файл в UTF-8 с CRLF: cmd читает bat кодовой страницей консоли, поэтому chcp стоит первым,
rem а переносы строк обязаны быть windows-овскими, иначе строки рассыпаются на обрубки.
setlocal
cd /d "%~dp0"

echo Собираю свежую сборку...
rem зовём по полному пути: cmd не везде ищет команды в текущей папке
call "%~dp0gradlew.bat" :app:fatJar --console=plain -q
if errorlevel 1 goto fail

rem самый новый jar: версия меняется, имя файла - вместе с ней
set "JAR="
for /f "delims=" %%f in ('dir /b /o-d "%~dp0app\build\libs\app-*-all.jar" 2^>nul') do (
    if not defined JAR set "JAR=%~dp0app\build\libs\%%f"
)
if not defined JAR goto fail

set "PORT="
if not "%~1"=="" set "PORT=--port %~1"

echo.
java -Xmx4g -Dfile.encoding=UTF-8 -jar "%JAR%" serve %PORT%
if errorlevel 1 goto fail
exit /b 0

:fail
echo.
echo Не получилось. Смотрите сообщение выше.
pause
exit /b 1
