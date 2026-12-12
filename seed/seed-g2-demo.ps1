<#!
.SYNOPSIS
  Charge les données de démonstration G2 dans les conteneurs déjà démarrés.
  Aucun volume n'est supprimé et les opérations sont idempotentes.
#>
param(
  [string]$IdentityMysql = 'ms-identite-ins-mysql',
  [string]$PharmacyDb = 'ms-pharmacy-sentinel-pharmacy-db-1',
  [string]$IdentityDatabase = 'identity_db',
  [string]$IdentityUser = 'identity',
  [string]$IdentityPassword = 'root',
  [string]$PharmacyDatabase = 'pharmacy',
  [string]$PharmacyUser = 'pharmacy'
)
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot

function Assert-Container($name) {
  $running = docker ps --format '{{.Names}}' | Where-Object { $_ -eq $name }
  if (-not $running) { throw "Le conteneur '$name' n'est pas démarré. Lancez d'abord les compose." }
}
function Invoke-Sql($container, $file, $command) {
  Get-Content -Raw -Encoding UTF8 $file | Invoke-Expression $command
  if ($LASTEXITCODE -ne 0) { throw "Échec du seeder: $file" }
}

Assert-Container $IdentityMysql
Assert-Container $PharmacyDb

$mysql = Join-Path $root 'seed\mysql\02-g2-accounts-demo.sql'
$pg = Join-Path $root 'seed\postgres\03-g2-full-demo.sql'
Write-Host '[seed-g2] Comptes, patients, rôles et identités MPI...' -ForegroundColor Cyan
Get-Content -Raw -Encoding UTF8 $mysql | docker exec -i $IdentityMysql mysql --protocol=tcp -u $IdentityUser ("-p$IdentityPassword") $IdentityDatabase
if ($LASTEXITCODE -ne 0) { throw 'Échec du seed MySQL G2.' }

Write-Host '[seed-g2] Pharmacies, médicaments, stocks, ruptures et demandes...' -ForegroundColor Cyan
Get-Content -Raw -Encoding UTF8 $pg | docker exec -i $PharmacyDb psql -v ON_ERROR_STOP=1 -U $PharmacyUser -d $PharmacyDatabase
if ($LASTEXITCODE -ne 0) { throw 'Échec du seed PostgreSQL G2.' }

Write-Host '[seed-g2] Comptes et données G2 chargés.' -ForegroundColor Green
Write-Host '[seed-g2] Les comptes ordinaires utilisent CIN + OTP.' -ForegroundColor Yellow
Write-Host '[seed-g2] Le SUPER_ADMIN reste celui configuré par SUPER_ADMIN_EMAIL dans ms-identite-ins/.env.' -ForegroundColor Yellow
