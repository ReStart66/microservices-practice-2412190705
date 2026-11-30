$ErrorActionPreference = 'Stop'
$Root = Split-Path -Parent $PSScriptRoot
Set-Location $Root

$envMap = @{}
Get-Content -LiteralPath (Join-Path $Root '.env') | ForEach-Object {
    if ($_ -match '^([^#=]+)=(.*)$') { $envMap[$matches[1]] = $matches[2] }
}
if (-not $envMap['DEMO_ADMIN_PASSWORD']) { throw 'DEMO_ADMIN_PASSWORD is required in .env' }
if (-not $envMap['NACOS_PASSWORD']) { throw 'NACOS_PASSWORD is required in .env' }

$BaseUrl = if ($env:BASE_URL) { $env:BASE_URL } else { "http://localhost:$($envMap['GATEWAY_PORT'])" }
$NacosUrl = if ($env:NACOS_CONSOLE_URL) { $env:NACOS_CONSOLE_URL } else { "http://localhost:$($envMap['NACOS_CONSOLE_PORT'])" }
$ConfigEnv = if ($envMap['CONFIG_ENV']) { $envMap['CONFIG_ENV'] } else { 'dev' }
$NamespaceId = if ($envMap['NACOS_NAMESPACE']) { $envMap['NACOS_NAMESPACE'] } else { 'public' }
$GroupName = if ($envMap['NACOS_CONFIG_GROUP']) { $envMap['NACOS_CONFIG_GROUP'] } else { 'PERSONAL_GROUP' }
$DataId = "part-service-$ConfigEnv.yaml"
$ConfigFile = Join-Path $Root "nacos-config/$ConfigEnv/$DataId"
if (-not (Test-Path -LiteralPath $ConfigFile)) { throw "config file not found: $ConfigFile" }

$nacosLogin = Invoke-RestMethod -Uri "$NacosUrl/v3/auth/user/login" -Method Post -Body @{ username = 'nacos'; password = $envMap['NACOS_PASSWORD'] }
$nacosHeaders = @{ Authorization = "Bearer $($nacosLogin.accessToken)"; accessToken = $nacosLogin.accessToken }

$appLogin = Invoke-RestMethod -Uri "$BaseUrl/api/auth/login" -Method Post -ContentType 'application/json' -Body (@{ username = 'admin'; password = $envMap['DEMO_ADMIN_PASSWORD'] } | ConvertTo-Json)
$appHeaders = @{ Authorization = "Bearer $($appLogin.token)" }

function Publish-NacosConfig([string]$Content) {
    Invoke-RestMethod -Uri "$NacosUrl/v3/console/cs/config" -Method Post -Headers $nacosHeaders -ContentType 'application/x-www-form-urlencoded' -Body @{
        dataId = $DataId; groupName = $GroupName; namespaceId = $NamespaceId; type = 'yaml'; content = $Content
    } | Out-Null
}

$originalContent = Get-Content -LiteralPath $ConfigFile -Raw
$expectedThreshold = [int]((Select-String -LiteralPath $ConfigFile -Pattern 'low-stock-threshold:\s*(\d+)' | Select-Object -First 1).Matches[0].Groups[1].Value)
Publish-NacosConfig $originalContent
$before = $null
for ($i = 0; $i -lt 30; $i++) {
    Start-Sleep -Seconds 1
    $before = Invoke-RestMethod -Uri "$BaseUrl/api/parts/config" -Headers $appHeaders
    if ([int]$before.lowStockThreshold -eq $expectedThreshold) { break }
}
if ($before.environment -ne $ConfigEnv) { throw "environment mismatch: expected=$ConfigEnv actual=$($before.environment)" }
if ([int]$before.lowStockThreshold -ne $expectedThreshold) { throw "threshold mismatch: expected=$expectedThreshold actual=$($before.lowStockThreshold)" }

$containerId = (docker compose ps -q part-service).Trim()
$startedBefore = (docker inspect $containerId --format '{{.State.StartedAt}}').Trim()
$targetThreshold = if ([int]$before.lowStockThreshold -eq 7) { 5 } else { 7 }

try {
    $targetContent = "maintenance:`n  environment: $ConfigEnv`n  part:`n    low-stock-threshold: $targetThreshold`n"
    Publish-NacosConfig $targetContent

    $after = $null
    for ($i = 0; $i -lt 30; $i++) {
        Start-Sleep -Seconds 1
        $after = Invoke-RestMethod -Uri "$BaseUrl/api/parts/config" -Headers $appHeaders
        if ([int]$after.lowStockThreshold -eq $targetThreshold) { break }
    }
    if ([int]$after.lowStockThreshold -ne $targetThreshold) {
        throw "dynamic refresh failed: expected=$targetThreshold actual=$($after.lowStockThreshold)"
    }

    $containerAfter = (docker compose ps -q part-service).Trim()
    $startedAfter = (docker inspect $containerAfter --format '{{.State.StartedAt}}').Trim()
    if ($containerId -ne $containerAfter) { throw 'part-service container changed during refresh' }
    if ($startedBefore -ne $startedAfter) { throw 'part-service restarted during refresh' }

    [PSCustomObject]@{
        status = 'PASS'
        environment = $before.environment
        dataId = $DataId
        group = $GroupName
        beforeThreshold = [int]$before.lowStockThreshold
        afterThreshold = [int]$after.lowStockThreshold
        sameContainer = $true
        sameStartedAt = $true
        container = $containerId
        startedAt = $startedBefore
    } | ConvertTo-Json
}
finally {
    Publish-NacosConfig $originalContent
}
