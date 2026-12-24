param([long]$Seed=87, [string]$Screens='', [switch]$CompileOnly)
$ErrorActionPreference='Stop'
$root=Split-Path -Parent $PSScriptRoot
$fx=Join-Path $env:LOCALAPPDATA 'roguelike-fx21'
$out=Join-Path $env:TEMP ('d-ui-'+[guid]::NewGuid())
$null=New-Item -ItemType Directory -Force $fx
$hashes=@{
    base='618A1149089D1459CC569CC10EAC05C5589A532473D09F35C1E9EA2C5B6DE50E'
    graphics='4B0981384551F39A0CA9679672F2ABBEDD9D0966763205534FCA230B1CF314A5'
    controls='DF877B7D330ABEED47F2CAE466A54F338CCCF9D81BF29C464F5A948EE49E4F72'
}
foreach ($name in $hashes.Keys) {
    $jar="javafx-$name-21.0.6-win.jar"
    $file=Join-Path $fx $jar
    if (!(Test-Path $file)) {
        Invoke-WebRequest "https://repo.maven.apache.org/maven2/org/openjfx/javafx-$name/21.0.6/$jar" -OutFile $file
    }
    if ((Get-FileHash $file).Hash -ne $hashes[$name]) {throw "Invalid JavaFX jar: $file"}
}
$modules=@('--module-path',$fx,'--add-modules','javafx.controls')
$null=New-Item -ItemType Directory $out
try {
    $path="$root/src/main/java;$root/src/d-contracts/java;$root/src/demo/java"
    & javac @modules -encoding UTF-8 -Xlint:all -Werror -sourcepath $path -d $out "$root/src/demo/java/com/roguelike/demo/Play.java"
    if ($LASTEXITCODE) {throw 'UI compilation failed'}
    if (!$CompileOnly) {
        & java @modules -cp "$out;$root/src/main/resources" com.roguelike.demo.Play "--seed=$Seed" "--screens=$Screens"
        if ($LASTEXITCODE) {throw 'Demo failed'}
    }
} finally {
    Remove-Item -LiteralPath $out -Recurse -Force
}
