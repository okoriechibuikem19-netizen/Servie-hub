# Restores an Atlas backup made by backup-atlas.ps1.
#
#   $env:ATLAS_URI = "mongodb+srv://..."
#   .\scripts\restore-atlas.ps1 -Archive backups\atlas-servicehub-....archive.gz -Drill
#       Drill (safe): restores into "servicehub_drill", compares document counts
#       with the live database, then deletes the drill copy. Do this monthly.
#
#   .\scripts\restore-atlas.ps1 -Archive backups\atlas-servicehub-....archive.gz
#       REAL restore: REPLACES the live data with the backup. Everything since the
#       backup is lost. Suspend the Render service first (Render → service →
#       Settings → Suspend), restore, then Resume. Everyone must log in again.
#
# Free (M0) clusters hold 512 MB: a drill needs room for a second copy.
# Use the BACKUP database user (role "Read and write to any database"), not the
# app's user: the app's user may only touch the servicehub database.
param(
  [Parameter(Mandatory = $true)][string]$Archive,
  [string]$Database = "servicehub",
  [switch]$Drill
)
$ErrorActionPreference = "Stop"
if (-not $env:ATLAS_URI) { throw "Set `$env:ATLAS_URI first (in this PowerShell window only)." }
if (-not (Test-Path $Archive)) { throw "Archive not found: $Archive" }

if ($Drill) {
  $target = "${Database}_drill"
  mongorestore --uri="$env:ATLAS_URI" --gzip --archive="$Archive" --nsFrom="$Database.*" --nsTo="$target.*" --drop
  if ($LASTEXITCODE -ne 0) { throw "Drill restore failed: this backup may not be usable." }
  $script = "const a=db.getSiblingDB('$Database'),b=db.getSiblingDB('$target');let bad=0;" +
    "b.getCollectionNames().forEach(c=>{const x=a.getCollection(c).countDocuments(),y=b.getCollection(c).countDocuments();" +
    "print(c.padEnd(24)+' live '+String(x).padStart(6)+'  backup '+String(y).padStart(6));if(y===0&&x>0)bad++});" +
    "b.getCollectionNames().forEach(c=>b.getCollection(c).drop());print(bad?'WARNING: empty collections in the backup':'Drill OK: backup restored and removed again')"
  if (Get-Command mongosh -ErrorAction SilentlyContinue) { mongosh "$env:ATLAS_URI" --quiet --eval $script }
  else { Write-Host "Restored into '$target'. Install mongosh to compare counts, then delete '$target' in Atlas → Browse Collections." }
  exit 0
}

Write-Host "This REPLACES the live '$Database' data in Atlas with $Archive." -ForegroundColor Yellow
$answer = Read-Host "Type the database name ($Database) to continue"
if ($answer -ne $Database) { Write-Host "Cancelled."; exit 1 }
mongorestore --uri="$env:ATLAS_URI" --gzip --archive="$Archive" --nsInclude="$Database.*" --drop
if ($LASTEXITCODE -ne 0) { throw "mongorestore failed; the database may be partly restored. Run it again." }
Write-Host "Restored. Resume the Render service; migrations already applied are skipped."
