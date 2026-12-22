param([string]$JsonJar, [string]$OutDir = (Join-Path $PSScriptRoot '..\build\tests'))
$ErrorActionPreference = 'Stop'
New-Item -ItemType Directory -Force $OutDir | Out-Null
if (!$JsonJar) {
    $JsonJar = Join-Path $OutDir 'json-20240303.jar'
    if (!(Test-Path $JsonJar)) {
        Invoke-WebRequest 'https://repo.maven.apache.org/maven2/org/json/json/20240303/json-20240303.jar' -OutFile $JsonJar
    }
}
if ((Get-FileHash $JsonJar).Hash -ne '3CF6CD6892E32E2B4C1C39E0F52F5248A2F5B37646FDFBB79A66B46B618414ED') { throw 'Unexpected JSON library.' }
$src=Join-Path $PSScriptRoot '..\app\src\main\java\cn\whalegirl\mobile'
javac -encoding UTF-8 --release 8 -Xlint:-options -cp $JsonJar -d $OutDir "$src\DiagnosticEvents.java" "$src\SetupPlan.java" "$src\Policy.java" "$src\Persona.java" "$src\Release.java" "$src\TurnTracker.java" "$src\LineText.java" "$src\Model.java" "$src\DialogueMemory.java" "$src\MemoryJournal.java" "$PSScriptRoot\..\tests\MemoryChecks.java" "$src\ChatMatch.java" "$src\ChatRule.java" "$src\Providers.java" "$PSScriptRoot\..\tests\HostChecks.java"
if ($LASTEXITCODE) { throw 'Test compile failed' }
java "-Dwhale.assets=$PSScriptRoot\..\app\src\main\assets" -cp "$JsonJar;$OutDir" cn.whalegirl.mobile.HostChecks
if ($LASTEXITCODE) { throw 'Test failed' }
java -cp "$JsonJar;$OutDir" cn.whalegirl.mobile.MemoryChecks
if ($LASTEXITCODE) { throw 'Memory checks failed' }
$fixtures = @(Get-ChildItem "$PSScriptRoot\..\tests\sender" -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName)
javac -encoding UTF-8 --release 8 -Xlint:-options -cp "$JsonJar;$OutDir" -d $OutDir "$src\ChatSender.java" "$src\ChatReadTest.java" "$src\ReplyParts.java" "$src\GroupQueue.java" "$src\GroupPage.java" "$src\GroupDriver.java" "$src\TouchMode.java" "$src\FollowState.java" "$src\BridgeLink.java" "$src\VisualCheck.java" @fixtures
if ($LASTEXITCODE) { throw 'Sender test compile failed' }
java -cp $OutDir cn.whalegirl.mobile.SenderChecks
if ($LASTEXITCODE) { throw 'Sender checks failed' }

java "-Djava.awt.headless=true" -cp $OutDir cn.whalegirl.mobile.VisionChecks
if ($LASTEXITCODE) { throw 'Vision checks failed' }

java -cp "$JsonJar;$OutDir" cn.whalegirl.mobile.GroupChecks
if ($LASTEXITCODE) { throw 'Multi-group checks failed' }

java -cp "$JsonJar;$OutDir" cn.whalegirl.mobile.LinkChecks
if ($LASTEXITCODE) { throw 'TalkBack link checks failed' }
