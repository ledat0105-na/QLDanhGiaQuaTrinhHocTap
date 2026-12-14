param(
    [string[]]$Tasks = @(
        ':server:rmiSmoke', ':server:apiSmoke', ':server:trackingSmoke', ':server:trackingPolicySmoke',
        ':server:duyetCongBoSmoke', ':server:lopSmoke', ':server:lopHocPhanSmoke', ':server:lopSinhVienSmoke',
        ':server:vanbanSmoke', ':server:nhapDiemSmoke', ':server:courseGradeSmoke', ':server:academicManagementSmoke',
        ':server:workflowSlideSmoke', ':server:step1And11CreditSmoke', ':server:phase9HardeningSmoke',
        ':server:phase91AcceptanceSmoke', ':server:productionReadinessSmoke', ':server:unifiedSocketSmoke',
        ':server:academicSocketMigrationSmoke', ':server:workflowSocketMigrationSmoke',
        ':client:workflowUiSmoke', ':client:nhapDiemUiSmoke', ':client:academicWindowsUiSmoke',
        ':client:roleUiRbacSmoke', ':client:workflowWindowSocketUiSmoke'
    ),
    [int]$TimeoutSeconds = 300
)

$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$out = Join-Path $root 'build\baseline\smokes'
New-Item -ItemType Directory -Force $out | Out-Null
$summaryTsv = Join-Path $out '_summary.tsv'
"Task`tStatus`tExitCode`tSeconds`tDetail" | Set-Content -Encoding UTF8 $summaryTsv

# Support comma-separated -Tasks values when invoked via powershell -File
$expandedTasks = @()
foreach ($item in $Tasks) {
    foreach ($part in ($item -split ',')) {
        $trimmed = $part.Trim()
        if ($trimmed) { $expandedTasks += $trimmed }
    }
}

$rows = @()
$passed = 0
$skipped = 0
$failed = 0

foreach ($t in $expandedTasks) {
    $name = $t.TrimStart(':').Replace(':', '_')
    $log = Join-Path $out "$name.log"
    $errLog = Join-Path $out "$name.err.log"
    $sw = [Diagnostics.Stopwatch]::StartNew()

    $psi = New-Object System.Diagnostics.ProcessStartInfo
    $psi.FileName = 'cmd.exe'
    $psi.Arguments = "/c `"$root\gradlew.bat`" $t --console=plain --rerun-tasks"
    $psi.WorkingDirectory = $root
    $psi.UseShellExecute = $false
    $psi.RedirectStandardOutput = $true
    $psi.RedirectStandardError = $true
    $psi.CreateNoWindow = $true

    $proc = New-Object System.Diagnostics.Process
    $proc.StartInfo = $psi
    [void]$proc.Start()
    $stdOutTask = $proc.StandardOutput.ReadToEndAsync()
    $stdErrTask = $proc.StandardError.ReadToEndAsync()

    $exited = $proc.WaitForExit($TimeoutSeconds * 1000)
    $timedOut = $false
    if (-not $exited) {
        $timedOut = $true
        try { & taskkill /PID $proc.Id /T /F 2>$null | Out-Null } catch {}
        try { if (-not $proc.HasExited) { $proc.Kill() } } catch {}
        $exitCode = -1
    } else {
        $proc.WaitForExit()
        $exitCode = $proc.ExitCode
    }
    $sw.Stop()

    $stdOutText = ''
    $stdErrText = ''
    try {
        if ($stdOutTask.Wait(5000)) { $stdOutText = $stdOutTask.Result }
    } catch {}
    try {
        if ($stdErrTask.Wait(5000)) { $stdErrText = $stdErrTask.Result }
    } catch {}

    $stdOutText | Set-Content -Encoding UTF8 $log
    $stdErrText | Set-Content -Encoding UTF8 $errLog

    $detail = ''
    if ($timedOut) {
        $status = 'FAIL'
        $detail = "TIMEOUT (${TimeoutSeconds}s)"
        $failed++
    } elseif ($exitCode -ne 0) {
        $status = 'FAIL'
        $errLine = ($stdErrText -split "`r?`n" | Where-Object { $_ -match 'AssertionError|Exception|FAILED' } | Select-Object -First 1)
        $detail = if ($errLine) { $errLine.Trim() } else { "EXIT $exitCode" }
        $failed++
    } elseif ($stdOutText -match '(?m)^(SKIPPED\b.*)$') {
        $status = 'SKIPPED'
        $detail = $Matches[1].Trim()
        $skipped++
    } else {
        $status = 'PASS'
        $detail = 'OK'
        $passed++
    }

    $sec = [math]::Round($sw.Elapsed.TotalSeconds, 1)
    $rows += [pscustomobject]@{ Task = $t; Status = $status; ExitCode = $exitCode; Seconds = $sec; Detail = $detail }
    "{0}`t{1}`t{2}`t{3}`t{4}" -f $t, $status, $exitCode, $sec, ($detail -replace "`t", ' ') | Add-Content -Encoding UTF8 $summaryTsv
}

$summaryLine = "SUMMARY: TOTAL=$($expandedTasks.Count) PASS=$passed SKIPPED=$skipped FAIL=$failed"
$tableText = ($rows | Format-Table -AutoSize | Out-String).TrimEnd()
($tableText + "`r`n`r`n" + $summaryLine) | Set-Content -Encoding UTF8 (Join-Path $out '_summary.txt')
'DONE' | Set-Content -Encoding UTF8 (Join-Path $out '_done.flag')

Write-Output $tableText
Write-Output ""
Write-Output $summaryLine

if ($failed -gt 0) { exit 1 }
exit 0
