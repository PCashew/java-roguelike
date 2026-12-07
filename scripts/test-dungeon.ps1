$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$tempRoot = [IO.Path]::GetFullPath([IO.Path]::GetTempPath())
$buildDir = Join-Path $tempRoot ('java-roguelike-dungeon-' + [Guid]::NewGuid().ToString('N'))
$null = New-Item -ItemType Directory -Path $buildDir
try {
    $sources = @(Get-ChildItem -LiteralPath (Join-Path $projectRoot 'src/main/java/com/roguelike/core/common') -Filter '*.java' | ForEach-Object FullName)
    $sources += Get-ChildItem -LiteralPath (Join-Path $projectRoot 'src/main/java/com/roguelike/core/dungeon') -Filter '*.java' | ForEach-Object FullName
    $sources += Get-ChildItem -LiteralPath (Join-Path $projectRoot 'src/test/java/com/roguelike/core/dungeon') -Filter '*.java' | ForEach-Object FullName
    & javac -encoding UTF-8 -Xlint:all -Werror -d $buildDir @sources
    if ($LASTEXITCODE -ne 0) { throw 'Dungeon compilation failed.' }
    foreach ($testClass in @('DungeonGeneratorTest', 'DungeonPreviewTest', 'DungeonRuntimeTest')) {
        & java -cp $buildDir ('com.roguelike.core.dungeon.' + $testClass) $projectRoot
        if ($LASTEXITCODE -ne 0) { throw "$testClass failed." }
    }
}
finally {
    $resolvedBuild = [IO.Path]::GetFullPath($buildDir)
    $tempPrefix = $tempRoot.TrimEnd([IO.Path]::DirectorySeparatorChar) + [IO.Path]::DirectorySeparatorChar
    if (-not $resolvedBuild.StartsWith($tempPrefix, [StringComparison]::OrdinalIgnoreCase) -or
        (Split-Path $resolvedBuild -Leaf) -notlike 'java-roguelike-dungeon-*') {
        throw 'Refusing to remove a build path outside the temporary directory.'
    }
    Remove-Item -LiteralPath $resolvedBuild -Recurse -Force
}
