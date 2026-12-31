$rootDir = Split-Path -Parent $PSScriptRoot
$backendDir = Join-Path $rootDir 'backend'
$frontendDir = Join-Path $rootDir 'frontend'
$envFile = Join-Path $backendDir '.env'

function New-RandomBytes([int] $count) {
    $bytes = New-Object byte[] $count
    [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
    return ,$bytes
}

function Get-EnvValue([string] $name) {
    $line = Get-Content $envFile | Where-Object { $_ -like "$name=*" } | Select-Object -First 1
    return ($line -split '=', 2)[1].Trim()
}

Write-Host '1/4 - Configuration (backend/.env)'
if (Test-Path $envFile) {
    Write-Host '      backend/.env existe deja : conserve tel quel.'
} else {
    $jwtSecret = [Convert]::ToBase64String((New-RandomBytes 32))
    $dbPassword = ([BitConverter]::ToString((New-RandomBytes 16)) -replace '-', '').ToLower()
    $lines = Get-Content (Join-Path $backendDir '.env.example') | ForEach-Object {
        if ($_ -like 'JWT_SECRET=*') { "JWT_SECRET=$jwtSecret" }
        elseif ($_ -like 'POSTGRES_PASSWORD=*') { "POSTGRES_PASSWORD=$dbPassword" }
        else { $_ }
    }
    [System.IO.File]::WriteAllLines($envFile, [string[]] $lines)
    Write-Host '      backend/.env cree, avec un secret JWT et un mot de passe de base generes aleatoirement.'
}

$dbUser = Get-EnvValue 'POSTGRES_USER'
$dbName = Get-EnvValue 'POSTGRES_DB'

Write-Host '2/4 - Base de donnees PostgreSQL (Docker Compose)'
Push-Location $backendDir
docker compose up -d
if ($LASTEXITCODE -ne 0) {
    Pop-Location
    Write-Host '      Docker Compose a echoue : verifier que Docker Desktop est demarre.'
    exit 1
}
$ready = $false
for ($attempt = 1; $attempt -le 30; $attempt++) {
    docker compose exec -T postgres pg_isready -U $dbUser -d $dbName | Out-Null
    if ($LASTEXITCODE -eq 0) {
        $ready = $true
        break
    }
    Start-Sleep -Seconds 1
}
if (-not $ready) {
    Pop-Location
    Write-Host '      PostgreSQL ne repond pas apres 30 secondes : verifier Docker Desktop.'
    exit 1
}
Write-Host "      PostgreSQL est pret : base $dbName creee avec le schema de db/init/01-schema.sql."

Write-Host '3/4 - Dependances du back (Maven)'
& .\mvnw.cmd -q -DskipTests compile
if ($LASTEXITCODE -ne 0) {
    Pop-Location
    Write-Host '      La compilation du back a echoue.'
    exit 1
}
Pop-Location

Write-Host '4/4 - Dependances du front (npm)'
Push-Location $frontendDir
npm ci
if ($LASTEXITCODE -ne 0) {
    Pop-Location
    Write-Host "      L'installation des dependances du front a echoue."
    exit 1
}
Pop-Location

Write-Host ''
Write-Host 'Installation terminee. Pour lancer DataShare :'
Write-Host '  API   : cd backend ; .\mvnw.cmd spring-boot:run   -> http://localhost:8080'
Write-Host '  Front : cd frontend ; npx ng serve                -> http://localhost:4200'