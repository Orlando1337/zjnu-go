<#
.SYNOPSIS
    浙师大助手（zjnu-go）本地一键打包 + 生成云更新 version.json + 可选发布到 GitHub Releases。
.EXAMPLE
    # 首次发版（自动保存仓库名到 .release-config.json，不自动上传，产物在 dist/ 下）
    .\scripts\release.ps1 -Repo "YourName/zjnu-go" -Notes "新增云更新"

    # 以后发版并自动递增版本号 + 上传到 GitHub Releases（需先执行一次 gh auth login）
    .\scripts\release.ps1 -Bump -VersionName "1.2.0" -Notes "修复已知问题" -Upload
#>
param(
    [string]$Repo = "",
    [string]$Mirror = "",
    [string]$VersionName = "",
    [switch]$Bump,
    [string]$Notes = "常规更新与问题修复",
    [switch]$ForceUpdate,
    [switch]$SkipTests,
    [switch]$DebugBuild,
    [switch]$Upload
)

$ErrorActionPreference = "Stop"

$ProjectRoot = Split-Path -Parent $PSScriptRoot
$GradleFile = Join-Path $ProjectRoot "app\build.gradle.kts"
$ConfigFile = Join-Path $ProjectRoot ".release-config.json"

if (-not (Test-Path $GradleFile)) {
    throw "未找到 $GradleFile"
}

# 1. 读取或保存默认 GitHub 仓库配置（.release-config.json 已加入 .gitignore）
if ([string]::IsNullOrWhiteSpace($Repo) -and (Test-Path $ConfigFile)) {
    $savedCfg = Get-Content $ConfigFile -Raw -Encoding UTF8 | ConvertFrom-Json
    if ($savedCfg.repo) { $Repo = [string]$savedCfg.repo }
    if ($savedCfg.mirror -ne $null -and -not $PSBoundParameters.ContainsKey("Mirror")) {
        $Mirror = [string]$savedCfg.mirror
    }
}

$Repo = $Repo.Trim()
if ($Repo -match '^https?://github\.com/([A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+?)(?:\.git)?/?$') {
    $Repo = $Matches[1]
}

if (-not [string]::IsNullOrWhiteSpace($Repo)) {
    if ($Repo -notmatch '^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$') {
        throw "Repo 格式应为 owner/repo，例如 YourName/zjnu-go，当前为: $Repo"
    }
    $cfgJson = @{ repo = $Repo; mirror = $Mirror } | ConvertTo-Json -Depth 2
    [System.IO.File]::WriteAllText($ConfigFile, $cfgJson, (New-Object System.Text.UTF8Encoding($false)))
    Write-Host "[*] 已记录更新仓库: $Repo (镜像默认: $Mirror)" -ForegroundColor Cyan
}

# 2. 读取（并按需递增）app/build.gradle.kts 中的 versionCode / versionName
$gradleText = [System.IO.File]::ReadAllText($GradleFile, [System.Text.Encoding]::UTF8)
$codeMatch = [regex]::Match($gradleText, 'versionCode\s*=\s*(\d+)')
$nameMatch = [regex]::Match($gradleText, 'versionName\s*=\s*"([^"]+)"')
if (-not $codeMatch.Success -or -not $nameMatch.Success) {
    throw "未能从 app/build.gradle.kts 解析 versionCode / versionName"
}

$curCode = [int]$codeMatch.Groups[1].Value
$curName = $nameMatch.Groups[1].Value
$newCode = $curCode
$newName = $curName

if ($Bump -or -not [string]::IsNullOrWhiteSpace($VersionName)) {
    $newCode = $curCode + 1
    if (-not [string]::IsNullOrWhiteSpace($VersionName)) {
        $newName = $VersionName.Trim().TrimStart('v', 'V')
    } else {
        $parts = $curName.Split('.')
        if ($parts.Length -eq 3 -and ($parts[2] -match '^\d+$')) {
            $newName = "$($parts[0]).$($parts[1]).$([int]$parts[2] + 1)"
        } else {
            $newName = "$curName.$newCode"
        }
    }
    $gradleText = [regex]::Replace($gradleText, 'versionCode\s*=\s*\d+', "versionCode = $newCode", 1)
    $gradleText = [regex]::Replace($gradleText, 'versionName\s*=\s*"[^"]+"', "versionName = `"$newName`"", 1)
    [System.IO.File]::WriteAllText($GradleFile, $gradleText, (New-Object System.Text.UTF8Encoding($false)))
    Write-Host "[+] 版本已更新: v$curName ($curCode) -> v$newName ($newCode)" -ForegroundColor Green
} else {
    Write-Host "[*] 当前版本: v$newName (versionCode=$newCode)" -ForegroundColor Cyan
}

# 3. 编译 APK（默认正式 Release + R8 瘦身 + 正式签名；加 -DebugBuild 才回退 Debug 测试签名）
$useRelease = -not $DebugBuild
if ($useRelease) {
    $ksPropsPath = Join-Path $ProjectRoot "keystore.properties"
    $hasEnvSigning = -not [string]::IsNullOrWhiteSpace($env:ZJNU_KEYSTORE_PATH) -and
        -not [string]::IsNullOrWhiteSpace($env:ZJNU_KEYSTORE_PASSWORD) -and
        -not [string]::IsNullOrWhiteSpace($env:ZJNU_KEY_ALIAS) -and
        -not [string]::IsNullOrWhiteSpace($env:ZJNU_KEY_PASSWORD)
    if (-not (Test-Path $ksPropsPath) -and -not $hasEnvSigning) {
        throw "未检测到正式签名配置（keystore.properties 或 ZJNU_KEYSTORE_* 环境变量）。请先参考 keystore.properties.example 配置正式 Keystore，或显式传 -DebugBuild。"
    }
}

Push-Location $ProjectRoot
try {
    if (-not $env:ANDROID_HOME) {
        $defaultSdk = Join-Path $env:LOCALAPPDATA "Android\Sdk"
        if (Test-Path $defaultSdk) { $env:ANDROID_HOME = $defaultSdk }
    }
    $gradleTasks = @()
    if (-not $SkipTests) { $gradleTasks += "testDebugUnitTest" }
    $gradleTasks += if ($useRelease) { "assembleRelease" } else { "assembleDebug" }
    $gradleArgs = $gradleTasks + @("--no-daemon")
    if (-not [string]::IsNullOrWhiteSpace($Repo)) {
        $gradleArgs += "-PzjnuUpdateRepo=$Repo"
    }
    if ($Mirror -ne $null) {
        $gradleArgs += "-PzjnuUpdateMirror=$Mirror"
    }
    Write-Host "[*] 正在执行: .\gradlew.bat $($gradleArgs -join ' ')" -ForegroundColor Cyan
    & .\gradlew.bat @gradleArgs
    if ($LASTEXITCODE -ne 0) {
        throw "Gradle 构建失败（退出码 $LASTEXITCODE）"
    }
} finally {
    Pop-Location
}

# 4. 打包产物 + 计算 SHA-256 + 生成 version.json
$builtApk = if ($useRelease) {
    Join-Path $ProjectRoot "app\build\outputs\apk\release\app-release.apk"
} else {
    Join-Path $ProjectRoot "app\build\outputs\apk\debug\app-debug.apk"
}
if (-not (Test-Path $builtApk)) {
    throw "构建完成但未找到已签名 APK: $builtApk（请确认 keystore.properties 中 storeFile/密码/别名正确，未生成 unsigned 包）"
}

$tag = "v$newName"
$distDir = Join-Path $ProjectRoot "dist\$tag"
New-Item -ItemType Directory -Force -Path $distDir | Out-Null

# 固定发布包名：所有版本统一使用 zjnu-go.apk，便于固定直链下载
$apkFileName = "zjnu-go.apk"
$destApk = Join-Path $distDir $apkFileName
Copy-Item -Path $builtApk -Destination $destApk -Force

$apkInfo = Get-Item $destApk
$sha256 = (Get-FileHash -Path $destApk -Algorithm SHA256).Hash.ToLowerInvariant()
$apkUrl = if (-not [string]::IsNullOrWhiteSpace($Repo)) {
    "https://github.com/$Repo/releases/download/$tag/$apkFileName"
} else {
    $apkFileName
}

$manifestObj = [ordered]@{
    versionCode  = $newCode
    versionName  = $newName
    apkUrl       = $apkUrl
    sha256       = $sha256
    sizeBytes    = [int64]$apkInfo.Length
    releaseNotes = $Notes
    publishedAt  = (Get-Date).ToString("yyyy-MM-ddTHH:mm:ssK")
    forceUpdate  = [bool]$ForceUpdate
}
$manifestJson = $manifestObj | ConvertTo-Json -Depth 4
$manifestPath = Join-Path $distDir "version.json"
[System.IO.File]::WriteAllText($manifestPath, $manifestJson, (New-Object System.Text.UTF8Encoding($false)))

Write-Host ""
Write-Host "================ 发布产物已生成 ================" -ForegroundColor Green
Write-Host "版本号   : v$newName (versionCode=$newCode)"
Write-Host "APK 路径 : $destApk ($([math]::Round($apkInfo.Length / 1MB, 2)) MB)"
Write-Host "SHA-256  : $sha256"
Write-Host "Manifest : $manifestPath"
Write-Host "================================================" -ForegroundColor Green

# 5. 可选：调用 GitHub CLI 一键发布到 GitHub Releases
if ($Upload) {
    if ([string]::IsNullOrWhiteSpace($Repo)) {
        throw "使用 -Upload 必须指定 -Repo `"owner/repo`""
    }
    $ghCmd = Get-Command gh -ErrorAction SilentlyContinue
    if (-not $ghCmd) {
        throw "未检测到 GitHub CLI (gh)，请手动把上面两个文件上传到 https://github.com/$Repo/releases/new"
    }
    & gh auth status 2>&1 | Out-Null
    if ($LASTEXITCODE -ne 0) {
        Write-Host "[!] 你尚未登录 GitHub CLI，请先运行一次: gh auth login" -ForegroundColor Yellow
        Write-Host "    登录后再次执行本脚本加 -Upload 即可自动发版，或手动上传上面两个文件到 GitHub Releases。"
        exit 1
    }

    Write-Host "[*] 正在上传至 GitHub Release ($Repo / $tag)..." -ForegroundColor Cyan
    & gh release view $tag --repo $Repo 2>&1 | Out-Null
    if ($LASTEXITCODE -eq 0) {
        & gh release upload $tag $destApk $manifestPath --repo $Repo --clobber
    } else {
        & gh release create $tag $destApk $manifestPath --repo $Repo --title "浙师大助手 $tag" --notes $Notes --latest
    }
    if ($LASTEXITCODE -ne 0) {
        throw "gh release 上传失败（退出码 $LASTEXITCODE）"
    }
    Write-Host "[+] 已发布到 GitHub Releases！手机端打开「账号 → 检查更新」即可在线更新。" -ForegroundColor Green
} else {
    Write-Host ""
    Write-Host "下一步（二选一）：" -ForegroundColor Cyan
    if (-not [string]::IsNullOrWhiteSpace($Repo)) {
        Write-Host "  1) 命令行一键上传（先 gh auth login 一次）："
        Write-Host "     gh release create $tag `"$destApk`" `"$manifestPath`" --repo $Repo --title `"浙师大助手 $tag`" --notes `"$Notes`" --latest"
        Write-Host "  2) 网页手动上传：打开 https://github.com/$Repo/releases/new ，Tag 填 $tag ，拖入上面两个文件并勾选 Set as the latest release。"
    } else {
        Write-Host "  1) 新建公开 GitHub 仓库（如 YourName/zjnu-go）"
        Write-Host "  2) 运行: .\scripts\release.ps1 -Repo `"YourName/zjnu-go`" -Upload"
    }
}
