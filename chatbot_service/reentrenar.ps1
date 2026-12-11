# Reentrenamiento con historias clinicas reales:
#   1) exporta las consultas finalizadas de PostgreSQL a casos_reales.csv
#   2) reentrena el modelo (casos redactados + casos reales) y actualiza metricas_modelo.json
# Si app.py esta corriendo, detecta el .pkl nuevo y lo carga sin reiniciar.
# Para hacerlo periodico, programalo en el Programador de tareas de Windows, por ejemplo semanal:
#   schtasks /Create /SC WEEKLY /D SUN /ST 03:00 /TN "PetClinic reentrenar" /TR "powershell -File <ruta>\reentrenar.ps1"
$ErrorActionPreference = "Stop"
Set-Location -Path $PSScriptRoot

$python = Join-Path $PSScriptRoot ".venv\Scripts\python.exe"
if (-not (Test-Path $python)) {
    Write-Error "No existe .venv: ejecuta primero run_chatbot.ps1 para crear el entorno."
}

& $python exportar_casos_reales.py
if ($LASTEXITCODE -ne 0) {
    Write-Warning "No se pudieron exportar los casos reales; se entrena con el CSV anterior (si existe)."
}
& $python train_model.py
exit $LASTEXITCODE
