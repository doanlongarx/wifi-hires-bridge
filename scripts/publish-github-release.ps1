param(
    [string]$Version = "",
    [ValidateSet("patch", "minor", "major", "")]
    [string]$Bump = "",
    [string]$Notes = "Cap nhat tinh nang va sua loi on dinh am thanh Wi-Fi Hi-Res Bridge.",
    [switch]$SkipBuild
)

$ErrorActionPreference = "Stop"
$RepoRoot = Split-Path -Parent $PSScriptRoot
Set-Location $RepoRoot

$GradleFile = Join-Path $RepoRoot "app\build.gradle.kts"
$gradleText = Get-Content $GradleFile -Raw

$curVerCode = [int]([regex]::Match($gradleText, 'versionCode\s*=\s*(\d+)').Groups[1].Value)
$curVerName = [regex]::Match($gradleText, 'versionName\s*=\s*"([^"]+)"').Groups[1].Value

if ([string]::IsNullOrWhiteSpace($Version)) {
    if (-not [string]::IsNullOrWhiteSpace($Bump)) {
        $parts = $curVerName.Split('.') | ForEach-Object { [int]$_ }
        while ($parts.Count -lt 3) { $parts += 0 }
        switch ($Bump) {
            "major" { $parts[0]++; $parts[1] = 0; $parts[2] = 0 }
            "minor" { $parts[1]++; $parts[2] = 0 }
            "patch" { $parts[2]++ }
        }
        $Version = "$($parts[0]).$($parts[1]).$($parts[2])"
        $NewVerCode = $curVerCode + 1
    } else {
        $Version = $curVerName
        $NewVerCode = $curVerCode
    }
} else {
    $Version = $Version.TrimStart('v', 'V')
    $NewVerCode = if ($Version -ne $curVerName) { $curVerCode + 1 } else { $curVerCode }
}

if ($Version -ne $curVerName -or $NewVerCode -ne $curVerCode) {
    Write-Host "Bumping version: $curVerName ($curVerCode) -> $Version ($NewVerCode)"
    $gradleText = [regex]::Replace($gradleText, 'versionCode\s*=\s*\d+', "versionCode = $NewVerCode")
    $gradleText = [regex]::Replace($gradleText, 'versionName\s*=\s*"[^"]+"', "versionName = `"$Version`"")
    Set-Content -Path $GradleFile -Value $gradleText -NoNewline
}

$ApkName = "WiFi-HiRes-Bridge-v$Version.apk"
$ApkOut = Join-Path $RepoRoot $ApkName

if (-not $SkipBuild) {
    if (Test-Path "D:\DevTools\jdk-21") {
        $env:JAVA_HOME = "D:\DevTools\jdk-21"
    }
    Write-Host "Building & testing release APK v$Version..."
    & "$RepoRoot\gradlew.bat" testDebugUnitTest assembleRelease "-Pkotlin.incremental=false" --no-daemon
    if ($LASTEXITCODE -ne 0) { throw "Gradle build failed ($LASTEXITCODE)" }
    Copy-Item -Force (Join-Path $RepoRoot "app\build\outputs\apk\release\app-release.apk") $ApkOut
    Copy-Item -Force $ApkOut (Join-Path $RepoRoot "WiFi-HiRes-Bridge-v1.0.0.apk")
} elseif (-not (Test-Path $ApkOut)) {
    Copy-Item -Force (Join-Path $RepoRoot "app\build\outputs\apk\release\app-release.apk") $ApkOut
}

$Tag = "v$Version"
git add -A
$dirty = git status --porcelain
if ($dirty) {
    git commit -m "chore(release): $Tag"
}
git push -u origin HEAD

$tagExists = git tag -l $Tag
if (-not $tagExists) {
    git tag -a $Tag -m "Release $Tag"
}
git push origin $Tag --force

$relExists = $false
try {
    gh release view $Tag *> $null
    if ($LASTEXITCODE -eq 0) { $relExists = $true }
} catch {}

if ($relExists) {
    gh release upload $Tag $ApkOut --clobber
    gh release edit $Tag --title "Wi-Fi Hi-Res Bridge $Tag" --notes $Notes
} else {
    gh release create $Tag $ApkOut --title "Wi-Fi Hi-Res Bridge $Tag" --notes $Notes --latest
}

Write-Host "DONE! Published GitHub Release $Tag with $ApkName"
