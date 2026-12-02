# Dot-sourced by the other .ps1 scripts: ask for AWS keys for this run only (never saved to disk).
# Already set AWS_ACCESS_KEY_ID / AWS_SECRET_ACCESS_KEY (or the TF_VAR_ equivalents) are reused.
if (-not $env:AWS_ACCESS_KEY_ID -and $env:TF_VAR_aws_access_key_id) {
    $env:AWS_ACCESS_KEY_ID = $env:TF_VAR_aws_access_key_id
    $env:AWS_SECRET_ACCESS_KEY = $env:TF_VAR_aws_secret_access_key
    if ($env:TF_VAR_aws_session_token) { $env:AWS_SESSION_TOKEN = $env:TF_VAR_aws_session_token }
}
if (-not $env:AWS_ACCESS_KEY_ID) {
    $env:AWS_ACCESS_KEY_ID = Read-Host 'AWS access key ID'
    $secure = Read-Host 'AWS secret access key' -AsSecureString
    $bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
    try { $env:AWS_SECRET_ACCESS_KEY = [Runtime.InteropServices.Marshal]::PtrToStringAuto($bstr) }
    finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr) }
}
# Terraform reads TF_VAR_*, the AWS CLI reads AWS_*: keep both in step for this window.
$env:TF_VAR_aws_access_key_id = $env:AWS_ACCESS_KEY_ID
$env:TF_VAR_aws_secret_access_key = $env:AWS_SECRET_ACCESS_KEY
Remove-Item Env:AWS_PROFILE -ErrorAction SilentlyContinue

function Invoke-Native {
    # Windows PowerShell does not stop on a failing .exe, so check the exit code ourselves.
    param([string]$What, [scriptblock]$Command)
    & $Command
    if ($LASTEXITCODE -ne 0) { throw "$What failed (exit code $LASTEXITCODE)" }
}
