#!/bin/sh
# Compiles everything and reproduces all results and the report (Java 11+, standard library only).
set -e
cd "$(dirname "$0")"
rm -rf out
mkdir out
javac -d out $(find src tests -name "*.java")
java -cp out pcp.PcpTests
java -cp out pcp.GenerateGraphs
java -Djava.awt.headless=true -cp out pcp.RunExperiments > results/run_log.txt
tail -n 3 results/run_log.txt
java -cp out pcp.ValidateSmall > results/validation_log.txt
cat results/validation_log.txt
java -Djava.awt.headless=true -cp out pcp.report.ReportBuilder
