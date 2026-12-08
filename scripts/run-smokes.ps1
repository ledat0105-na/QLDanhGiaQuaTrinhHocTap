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
"Task`tStatus`tExitCode`tSeconds" | Set-Content -Encoding UTF8 $summaryTsv

$rows = @()
$failed = 0
foreach ($t in $Tasks) {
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
    if (-not $exited) {
        try { $proc.Kill() } catch {}
        $exitCode = -1
        $status = 'TIMEOUT'
        $failed++
    } else {
        $proc.WaitForExit()
        $exitCode = $proc.ExitCode
        $status = if ($exitCode -eq 0) { 'PASS' } else { 'FAIL' }
        if ($exitCode -ne 0) { $failed++ }
    }
    $sw.Stop()

    try { $stdOutTask.GetAwaiter().GetResult() | Set-Content -Encoding UTF8 $log } catch {}
    try { $stdErrTask.GetAwaiter().GetResult() | Set-Content -Encoding UTF8 $errLog } catch {}

    $sec = [math]::Round($sw.Elapsed.TotalSeconds, 1)
    $rows += [pscustomobject]@{ Task = $t; Status = $status; ExitCode = $exitCode; Seconds = $sec }
    "{0}`t{1}`t{2}`t{3}" -f $t, $status, $exitCode, $sec | Add-Content -Encoding UTF8 $summaryTsv
}

$rows | Format-Table -AutoSize | Out-String | Set-Content -Encoding UTF8 (Join-Path $out '_summary.txt')
'DONE' | Set-Content -Encoding UTF8 (Join-Path $out '_done.flag')
$rows | Format-Table -AutoSize
if ($failed -gt 0) { exit 1 }
exit 0
