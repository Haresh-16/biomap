# Restart the API (and the worker, if it is running) so they pull the latest images and settings.
# Usage: powershell -ExecutionPolicy Bypass -File "D:\path\to\biomap\infra\scripts\restart-services.ps1" [api|worker|all]
param([ValidateSet('api', 'worker', 'all')][string]$Target = 'all')
$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot '_AwsCredentials.ps1')
$tf = (Resolve-Path (Join-Path $PSScriptRoot '..\terraform')).Path

function Restart-OnInstance([string]$Output, [string]$Service) {
    $id = & terraform "-chdir=$tf" output -raw $Output
    if ($LASTEXITCODE -ne 0) { throw "terraform output $Output failed" }
    $cmd = & aws ssm send-command --instance-ids $id --document-name AWS-RunShellScript `
        --parameters "commands=systemctl restart $Service" --query Command.CommandId --output text
    if ($LASTEXITCODE -ne 0) { Write-Warning "Could not reach $Service on $id (a stopped worker is normal)"; return }
    Write-Host "Restart sent to $Service on $id (command $cmd)"
}

if ($Target -in 'api', 'all') { Restart-OnInstance 'api_instance_id' 'biomap-api' }
if ($Target -in 'worker', 'all') { Restart-OnInstance 'worker_instance_id' 'biomap-worker' }
