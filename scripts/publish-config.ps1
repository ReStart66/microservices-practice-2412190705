$ErrorActionPreference = 'Stop'
$Root = Split-Path -Parent $PSScriptRoot
Set-Location $Root
$envMap = @{}
Get-Content -LiteralPath (Join-Path $Root '.env') | ForEach-Object {
    if ($_ -match '^([^#=]+)=(.*)$') { $envMap[$matches[1]] = $matches[2] }
}
if (-not $envMap['NACOS_PASSWORD']) { throw 'NACOS_PASSWORD is required in .env' }

$NacosUrl = if ($env:NACOS_CONSOLE_URL) { $env:NACOS_CONSOLE_URL } else { "http://localhost:$($envMap['NACOS_CONSOLE_PORT'])" }
$NamespaceId = if ($envMap['NACOS_NAMESPACE']) { $envMap['NACOS_NAMESPACE'] } else { 'public' }
$GroupName = if ($envMap['NACOS_CONFIG_GROUP']) { $envMap['NACOS_CONFIG_GROUP'] } else { 'PERSONAL_GROUP' }
$login = Invoke-RestMethod -Uri "$NacosUrl/v3/auth/user/login" -Method Post -Body @{ username = 'nacos'; password = $envMap['NACOS_PASSWORD'] }
$headers = @{ Authorization = "Bearer $($login.accessToken)"; accessToken = $login.accessToken }

$files = @(
    'nacos-config/common-mysql.yaml',
    'nacos-config/common-feign.yaml',
    'nacos-config/dev/part-service-dev.yaml',
    'nacos-config/dev/work-order-service-dev.yaml',
    'nacos-config/dev/gateway-service-dev.yaml',
    'nacos-config/test/part-service-test.yaml',
    'nacos-config/test/work-order-service-test.yaml',
    'nacos-config/test/gateway-service-test.yaml'
)
foreach ($file in $files) {
    $path = Join-Path $Root $file
    $dataId = Split-Path $path -Leaf
    $content = Get-Content -LiteralPath $path -Raw
    Invoke-RestMethod -Uri "$NacosUrl/v3/console/cs/config" -Method Post -Headers $headers -ContentType 'application/x-www-form-urlencoded' -Body @{
        dataId = $dataId; groupName = $GroupName; namespaceId = $NamespaceId; type = 'yaml'; content = $content
    } | Out-Null
    Write-Output "published $dataId"
}
Write-Output "Nacos configs published to namespace=$NamespaceId group=$GroupName"
