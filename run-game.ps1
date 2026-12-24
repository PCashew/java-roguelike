param([switch]$Smoke)
$ErrorActionPreference='Stop'
Set-Location $PSScriptRoot
Get-Command java,javac -ErrorAction Stop | Out-Null
$fx=Join-Path $env:LOCALAPPDATA 'roguelike-fx21'
$out=Join-Path $env:TEMP ('d-ui-'+[guid]::NewGuid())
$null=New-Item -ItemType Directory -Force $fx
$hashes=@{
    media="59FBB279C303EB9A4598CA88228884BBC267F287769B6D22AF8E65B923AF25A6"
    base='618A1149089D1459CC569CC10EAC05C5589A532473D09F35C1E9EA2C5B6DE50E'
    graphics='4B0981384551F39A0CA9679672F2ABBEDD9D0966763205534FCA230B1CF314A5'
    controls='DF877B7D330ABEED47F2CAE466A54F338CCCF9D81BF29C464F5A948EE49E4F72'
}
foreach ($name in $hashes.Keys) {
    $jar="javafx-$name-21.0.6-win.jar"
    $file=Join-Path $fx $jar
    if (!(Test-Path $file)) {
        Invoke-WebRequest -UseBasicParsing "https://repo.maven.apache.org/maven2/org/openjfx/javafx-$name/21.0.6/$jar" -OutFile $file
    }
    if ([BitConverter]::ToString([Security.Cryptography.SHA256]::Create().ComputeHash([IO.File]::ReadAllBytes($file))).Replace("-","") -ne $hashes[$name]) {throw "Invalid JavaFX jar: $file"}
}
$modules=@('--module-path',$fx,'--add-modules','javafx.controls,javafx.media')
$null=New-Item -ItemType Directory $out
try {
    $files=Get-ChildItem src/main/java -Recurse -Filter *.java | ForEach-Object FullName
    Write-Host 'Compiling Star Expedition...'
    & javac -encoding UTF-8 -d $out @modules @files
    if ($LASTEXITCODE) {throw 'Compilation failed'}
    $entry=if ($Smoke) {'IntegrationSmokeMain'} else {'MainApp'}
    & java -cp "$out;src/main/resources" @modules "com.roguelike.app.$entry"
    if ($LASTEXITCODE) {throw 'Game failed'}
} finally {
    Remove-Item -LiteralPath $out -Recurse -Force
}
