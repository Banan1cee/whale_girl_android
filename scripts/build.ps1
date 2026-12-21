# Windows / PowerShell 7. Android SDK platform 35 and Build Tools 35.0.0.
param(
    [ValidateSet('all','arm64-v8a')][string]$Abi = 'all',
    [string]$Sdk = $env:ANDROID_HOME,
    [string]$ToolsVersion = '35.0.0',
    [string]$OutDir = (Join-Path $PSScriptRoot '..\build\standalone')
)
$ErrorActionPreference = 'Stop'
if (!$Sdk) { throw 'Pass -Sdk or define ANDROID_HOME.' }
$tools = Join-Path $Sdk "build-tools\$ToolsVersion"
$android = Join-Path $Sdk 'platforms\android-35\android.jar'
$src = Join-Path $PSScriptRoot '..\app\src\main'
New-Item -ItemType Directory -Force $OutDir | Out-Null
$destination=(Resolve-Path -LiteralPath $OutDir).Path
$jobName=[guid]::NewGuid().ToString('N')
$build=Join-Path $destination $jobName
New-Item -ItemType Directory -Path $build -ErrorAction Stop | Out-Null
try {
New-Item -ItemType Directory -Force "$build\classes","$build\gen","$build\dex" | Out-Null
function Invoke-BuildCommand($binary, [string[]]$params) {
    & $binary @params
    if ($LASTEXITCODE -ne 0) { throw "$binary failed ($LASTEXITCODE)" }
}
$aar=Join-Path $PSScriptRoot '..\app\libs\onnxruntime-android-1.22.0.aar'
if ((Get-FileHash $aar).Hash -ne '04A4617A9C797CF49225595E45B5546081CB34C86AC817581141577D3B7DBFE2') { throw 'Wrong ONNX Runtime artifact' }
if ((Get-FileHash "$src\assets\ch_PP-OCRv4_rec_mobile.onnx").Hash -ne '48fc40f24f6d2a207a2b1091d3437eb3cc3eb6b676dc3ef9c37384005483683b') { throw 'Wrong OCR model' }
[System.IO.Compression.ZipFile]::ExtractToDirectory($aar,"$build\ort")
$ort="$build\ort\classes.jar"
# The archive is extracted into a fresh per-build directory.
Rename-Item -LiteralPath "$build\ort\jni" -NewName 'lib'
# Standalone aapt2 needs the namespace and versions normally supplied by AGP.
$manifest = (Get-Content "$src\AndroidManifest.xml" -Raw).Replace('<manifest ', '<manifest package="cn.whalegirl.mobile" ')
Set-Content "$build\AndroidManifest.xml" $manifest -Encoding utf8NoBOM
Invoke-BuildCommand "$tools\aapt2.exe" @('compile','--dir',"$src\res",'-o',"$build\res.zip")
Invoke-BuildCommand "$tools\aapt2.exe" @('link','-I',$android,'--manifest',"$build\AndroidManifest.xml",'--java',"$build\gen",'--min-sdk-version','28','--target-sdk-version','35','--version-code','38','--version-name','0.8.0','-A',"$src\assets",'-o',"$build\base.apk","$build\res.zip")
$files = @(Get-ChildItem "$src\java","$build\gen" -Recurse -Filter *.java | Select-Object -ExpandProperty FullName)
Invoke-BuildCommand 'javac' (@('-encoding','UTF-8','-source','8','-target','8','-Xlint:-options','-classpath',$ort,'-bootclasspath',"$android;$tools\core-lambda-stubs.jar",'-d',"$build\classes") + $files)
Invoke-BuildCommand 'jar' @('cf',"$build\classes.jar",'-C',"$build\classes",'.')
Invoke-BuildCommand 'java' @('-cp',"$tools\lib\d8.jar",'com.android.tools.r8.D8','--lib',$android,'--min-api','28','--output',"$build\dex","$build\classes.jar",$ort)
$native = if ($Abi -eq 'all') { 'lib' } else { 'lib/arm64-v8a' }
Invoke-BuildCommand 'jar' @('uf',"$build\base.apk",'-C',"$build\dex",'classes.dex','-C',"$build\ort",$native)
Invoke-BuildCommand "$tools\zipalign.exe" @('-P','16','4',"$build\base.apk","$build\aligned.apk")
$ks = Join-Path $OutDir 'debug.keystore'
if (!(Test-Path $ks)) {
    Invoke-BuildCommand 'keytool' @('-genkeypair','-keystore',$ks,'-storepass','android','-keypass','android','-alias','androiddebugkey','-keyalg','RSA','-keysize','2048','-validity','10000','-dname','CN=Android Debug,O=Android,C=US')
}
$fileName = if ($Abi -eq 'all') { 'WhaleGirl-0.8.0.apk' } else { 'WhaleGirl-0.8.0-arm64-v8a.apk' }
$apk = Join-Path $OutDir $fileName
Invoke-BuildCommand 'java' @('-jar',"$tools\lib\apksigner.jar",'sign','--ks',$ks,'--ks-pass','pass:android','--v4-signing-enabled','false','--out',$apk,"$build\aligned.apk")
Invoke-BuildCommand 'java' @('-jar',"$tools\lib\apksigner.jar",'verify','--verbose',$apk)
Invoke-BuildCommand "$tools\zipalign.exe" @('-c','-P','16','4',$apk)
Get-FileHash $apk -Algorithm SHA256
} finally {
    # Keep the signed APK and its reusable keystore. Never follow a link or
    # traverse any folder other than the empty staging directory created above.
    $stage=Get-Item -LiteralPath $build -Force -ErrorAction SilentlyContinue
    if ($stage -and $stage.Name -ceq $jobName -and $jobName -cmatch '^[0-9a-f]{32}$' -and
        $stage.FullName -eq $build -and $stage.Parent.FullName -eq $destination -and
        !($stage.Attributes -band [IO.FileAttributes]::ReparsePoint) -and
        !((Get-Item -LiteralPath $destination -Force).Attributes -band [IO.FileAttributes]::ReparsePoint) -and
        !(Get-ChildItem -LiteralPath $build -Force -Recurse | Where-Object { $_.Attributes -band [IO.FileAttributes]::ReparsePoint } | Select-Object -First 1)) {
        Remove-Item -LiteralPath $stage.FullName -Recurse -Force
    }
}
