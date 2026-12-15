# Calamidade Compute Engine, phase A: runs the pure-Java baseline and the GPU probe three times each (Windows).
# Close the game and the browser first. Every run keeps its own output folder under build\compute-baseline\ and
# build\compute-gpu-probe\. See engineering-knowledge/benchmarks/phase-a-baselines.md.
$ErrorActionPreference = 'Stop'
Set-Location (Join-Path $PSScriptRoot '..\..')
1..3 | ForEach-Object {
    & .\gradlew.bat --no-daemon computeBaseline
    if ($LASTEXITCODE -ne 0) { throw "computeBaseline run $_ failed" }
}
1..3 | ForEach-Object {
    & .\gradlew.bat --no-daemon computeGpuProbe
    if ($LASTEXITCODE -ne 0) { Write-Warning "GPU probe run $_ failed; see the log above" }
}
Write-Host 'Done. Send build\compute-baseline and build\compute-gpu-probe.'
