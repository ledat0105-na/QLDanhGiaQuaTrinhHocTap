param(
    [string]$Database = 'quan_ly_thuc_tap',
    [string]$OutputDirectory = (Join-Path (Split-Path -Parent $PSScriptRoot) 'backups'),
    [string]$UploadDirectory = $(if ($env:WORKFLOW_UPLOAD_DIR) { $env:WORKFLOW_UPLOAD_DIR } else { Join-Path (Split-Path -Parent $PSScriptRoot) 'data\workflow-files' }),
    [string]$DumpExecutable = 'C:\Program Files\MySQL\MySQL Server 8.0\bin\mysqldump.exe'
)

$ErrorActionPreference = 'Stop'
if (-not $env:DB_USER -or -not $env:DB_PASSWORD) {
    throw 'Set DB_USER and DB_PASSWORD in this PowerShell session before starting the backup.'
}
if (-not (Test-Path -LiteralPath $DumpExecutable -PathType Leaf)) {
    throw "mysqldump was not found at '$DumpExecutable'. Pass -DumpExecutable with the MySQL installation path."
}
if (-not (Test-Path -LiteralPath $UploadDirectory -PathType Container)) {
    throw "Workflow upload directory '$UploadDirectory' does not exist. Confirm WORKFLOW_UPLOAD_DIR and stop the server before backing up."
}

$OutputDirectory = [IO.Path]::GetFullPath($OutputDirectory)
$UploadDirectory = [IO.Path]::GetFullPath($UploadDirectory)
New-Item -ItemType Directory -Path $OutputDirectory -Force | Out-Null
$stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
$stage = Join-Path $OutputDirectory "workflow-$stamp"
$archive = "$stage.zip"
$optionFile = Join-Path ([IO.Path]::GetTempPath()) "mysql-backup-$([guid]::NewGuid().ToString('N')).cnf"
New-Item -ItemType Directory -Path $stage | Out-Null

try {
    $config = "[client]`r`nuser=$($env:DB_USER)`r`npassword=$($env:DB_PASSWORD.Replace('\', '\\').Replace('"', '\"'))`r`nhost=127.0.0.1`r`nport=3306`r`n"
    [IO.File]::WriteAllText($optionFile, $config, [Text.UTF8Encoding]::new($false))
    $acl = New-Object Security.AccessControl.FileSecurity
    $acl.SetAccessRuleProtection($true, $false)
    $identity = [Security.Principal.WindowsIdentity]::GetCurrent().User
    $rule = New-Object Security.AccessControl.FileSystemAccessRule($identity, 'Read, Write', 'Allow')
    $acl.AddAccessRule($rule)
    Set-Acl -LiteralPath $optionFile -AclObject $acl

    $dumpPath = Join-Path $stage 'database.sql'
    & $DumpExecutable "--defaults-extra-file=$optionFile" '--single-transaction' '--routines' '--events' '--triggers' '--databases' $Database '--result-file' $dumpPath
    if ($LASTEXITCODE -ne 0) { throw "mysqldump failed with exit code $LASTEXITCODE." }

    $evidencePath = Join-Path $stage 'workflow-files'
    New-Item -ItemType Directory -Path $evidencePath | Out-Null
    Get-ChildItem -LiteralPath $UploadDirectory -Force | Copy-Item -Destination $evidencePath -Recurse -Force
    Compress-Archive -LiteralPath $stage -DestinationPath $archive -CompressionLevel Optimal
    Write-Output "Backup created: $archive"
}
finally {
    Remove-Item -LiteralPath $optionFile -Force -ErrorAction SilentlyContinue
    Remove-Item -LiteralPath $stage -Recurse -Force -ErrorAction SilentlyContinue
}
