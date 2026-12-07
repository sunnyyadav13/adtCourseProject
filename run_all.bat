@echo off
rem Compiles everything and reproduces all results and the report (Java 11+, standard library only).
cd /d "%~dp0"
if exist out rmdir /s /q out
mkdir out || exit /b 1
(for %%F in (src\pcp\*.java) do @echo src/pcp/%%~nxF) > sources.txt
(for %%F in (src\pcp\report\*.java) do @echo src/pcp/report/%%~nxF) >> sources.txt
(for %%F in (tests\pcp\*.java) do @echo tests/pcp/%%~nxF) >> sources.txt
javac -d out @sources.txt || exit /b 1
del sources.txt
java -cp out pcp.PcpTests || exit /b 1
java -cp out pcp.GenerateGraphs || exit /b 1
java -Djava.awt.headless=true -cp out pcp.RunExperiments > results\run_log.txt || exit /b 1
java -cp out pcp.ValidateSmall > results\validation_log.txt || exit /b 1
type results\validation_log.txt
java -Djava.awt.headless=true -cp out pcp.report.ReportBuilder || exit /b 1
