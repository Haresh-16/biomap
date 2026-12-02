# Build the frontend with production settings from Terraform and publish it to S3 + CloudFront.
# Usage, from anywhere in PowerShell:
#   powershell -ExecutionPolicy Bypass -File "D:\path\to\biomap\infra\scripts\deploy-frontend.ps1"
$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot '_AwsCredentials.ps1')

$root = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$tf = Join-Path $root 'infra\terraform'
$fe = Join-Path $root 'frontend'

Write-Host 'Reading Terraform outputs...'
$frontendEnv = (& terraform "-chdir=$tf" output -raw frontend_env) -join "`n"
if ($LASTEXITCODE -ne 0) { throw 'terraform output failed (has terraform apply finished?)' }
$bucket = & terraform "-chdir=$tf" output -raw web_bucket
$dist = & terraform "-chdir=$tf" output -raw cloudfront_distribution_id
$appUrl = & terraform "-chdir=$tf" output -raw app_url
[IO.File]::WriteAllText((Join-Path $fe '.env.production'), $frontendEnv)

Push-Location $fe
try {
    Write-Host 'Installing packages and building...'
    Invoke-Native 'npm ci' { npm ci }
    Invoke-Native 'npm run build' { npm run build }

    Write-Host "Uploading to s3://$bucket ..."
    # Hashed assets cache forever; index.html must always be revalidated.
    Invoke-Native 'upload assets' { aws s3 sync dist/assets "s3://$bucket/assets" --delete --cache-control 'public,max-age=31536000,immutable' }
    Invoke-Native 'upload index.html' { aws s3 cp dist/index.html "s3://$bucket/index.html" --cache-control 'no-cache' }
    Invoke-Native 'CloudFront invalidation' { aws cloudfront create-invalidation --distribution-id $dist --paths '/index.html' | Out-Null }
}
finally { Pop-Location }

Write-Host "Deployed: $appUrl" -ForegroundColor Green
