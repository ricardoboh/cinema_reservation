param(
    [string]$MockitoAgentJar
)

$ErrorActionPreference = 'Stop'
Push-Location $PSScriptRoot
try {
    $mavenArgs = @('clean', 'verify')
    if ($MockitoAgentJar) {
        if (-not (Test-Path -LiteralPath $MockitoAgentJar -PathType Leaf)) {
            throw "Mockito agent jar not found: $MockitoAgentJar"
        }
        $mavenArgs = @("-DargLine=-javaagent:$MockitoAgentJar") + $mavenArgs
    }

    & .\mvnw.cmd @mavenArgs
    $exitCode = $LASTEXITCODE
} finally {
    Pop-Location
}

exit $exitCode
