@echo off
cd /d "%~dp0"
java -Xms12m -XX:+UseSerialGC -cp "build/classes;.tools/*" paw.Local %*
pause
