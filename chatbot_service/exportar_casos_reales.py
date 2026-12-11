"""
Exporta las historias clinicas reales de PostgreSQL a casos_reales.csv para reentrenar el modelo.

Fuente: consultas FINALIZADAS (tabla consultas + mascotas). Al finalizar el triaje en el panel
veterinario (VeterinariaController.finalizarTriaje) la consulta guarda en "observaciones" bloques
de texto como:

    Urgencia clasificada: Alta
    Sintomas observados: vomitos desde ayer, decaido...
    Diagnostico: Gastroenteritis aguda
    ...

La urgencia y el diagnostico los confirma el veterinario, por eso son las ETIQUETAS reales.
Los signos vitales (peso, temperatura, FC, FR) son los medidos en la consulta.

No se usa diagnosticos_ia como etiqueta: guarda lo que predijo el propio modelo, y entrenar con
sus propias respuestas solo reforzaria sus errores.

El CSV no incluye nombres de mascotas ni de tutores. Contiene texto clinico real: no lo subas al
repositorio (esta en .gitignore).

Conexion (variables de entorno o chatbot_service/.env, mismos nombres que usa Spring):
    DB_HOST (localhost), DB_PORT (5432), DB_NAME (veterinaria_pet_clinic), DB_USER (postgres), DB_PASSWORD

Uso:  py -3 exportar_casos_reales.py [--salida casos_reales.csv]
"""

import argparse
import csv
import os
import re
import sys
import unicodedata
from datetime import date, datetime

from dotenv import load_dotenv

BASE_DIR = os.path.dirname(os.path.abspath(__file__))
SALIDA_POR_DEFECTO = os.path.join(BASE_DIR, "casos_reales.csv")

COLUMNAS = ["consulta_id", "fecha", "especie", "edad", "peso", "temperatura",
            "frecuencia_cardiaca", "frecuencia_respiratoria", "sintomas", "nivel", "diagnostico"]

# Opciones del select "urgencia" del formulario de finalizar triaje -> clases del modelo
URGENCIA_A_NIVEL = {
    "critica": "EMERGENCIA_CRITICA",
    "alta": "URGENCIA_ALTA",
    "media": "PRIORIDAD_MEDIA",
    "baja": "CONSULTA_GENERAL",
}

# Titulos de los bloques que escribe finalizarTriaje (sin acentos y en minusculas)
TITULOS_BLOQUES = {
    "urgencia clasificada": "urgencia",
    "sintomas observados": "sintomas",
    "diagnostico": "diagnostico",
    "plan de tratamiento": "tratamiento",
    "medicacion prescrita": "medicacion",
    "recomendaciones y cuidados": "recomendaciones",
}

CONSULTA_SQL = """
    SELECT c.id, c.fecha_consulta, c.motivo_consulta, c.observaciones,
           c.peso, c.temperatura, c.frecuencia_cardiaca, c.frecuencia_respiratoria,
           m.especie, m.edad, m.fecha_nacimiento
      FROM consultas c
      JOIN mascotas m ON m.id = c.mascota_id
     WHERE UPPER(c.estado) = 'FINALIZADA'
       AND c.observaciones IS NOT NULL
     ORDER BY c.id
"""


def sin_acentos(texto):
    texto = unicodedata.normalize("NFKD", str(texto or ""))
    return "".join(ch for ch in texto if not unicodedata.combining(ch)).lower().strip()


def separar_bloques(observaciones):
    """
    Devuelve (texto_inicial, {campo: valor}). El texto inicial es lo que se escribio al iniciar el
    triaje (observaciones del veterinario, "Plan: ..." y "Triaje ML: ..."). Un valor puede ocupar
    varias lineas si el veterinario uso saltos de linea en el textarea.
    """
    inicial, bloques, actual = [], {}, None
    for linea in str(observaciones or "").splitlines():
        m = re.match(r"^\s*([^:]{3,40}):\s*(.*)$", linea)
        clave = TITULOS_BLOQUES.get(sin_acentos(m.group(1))) if m else None
        if clave:
            actual = clave
            bloques[actual] = m.group(2).strip()
        elif actual:
            bloques[actual] = (bloques[actual] + " " + linea.strip()).strip()
        else:
            inicial.append(linea.strip())
    return " ".join(x for x in inicial if x), bloques


def limpiar_texto_inicial(texto):
    """Quita del texto inicial el plan y la sugerencia del modelo ("Triaje ML"): no son sintomas."""
    partes = [p.strip() for p in texto.split("|")]
    return " ".join(p for p in partes if p and not re.match(r"^(plan|triaje ml)\s*:", sin_acentos(p)))


def edad_en_anios(edad, fecha_nacimiento, fecha_consulta):
    if fecha_nacimiento:
        ref = fecha_consulta.date() if isinstance(fecha_consulta, datetime) else (fecha_consulta or date.today())
        dias = (ref - fecha_nacimiento).days
        if dias >= 0:
            return round(dias / 365.25, 2)
    return edad if edad is not None else ""


def fila_desde_consulta(registro):
    (cid, fecha, motivo, observaciones, peso, temperatura, fc, fr, especie, edad, nacimiento) = registro
    inicial, bloques = separar_bloques(observaciones)

    nivel = URGENCIA_A_NIVEL.get(sin_acentos(bloques.get("urgencia", "")))
    if not nivel:
        return None, "sin urgencia clasificada"

    sintomas = " ".join(t for t in (
        (motivo or "").strip(),
        limpiar_texto_inicial(inicial),
        bloques.get("sintomas", ""),
    ) if t)
    if len(sintomas) < 5:
        return None, "sin sintomas"

    return {
        "consulta_id": cid,
        "fecha": fecha.isoformat(timespec="seconds") if isinstance(fecha, datetime) else (fecha or ""),
        "especie": especie or "",
        "edad": edad_en_anios(edad, nacimiento, fecha),
        "peso": "" if peso is None else peso,
        "temperatura": "" if temperatura is None else temperatura,
        "frecuencia_cardiaca": "" if fc is None else fc,
        "frecuencia_respiratoria": "" if fr is None else fr,
        "sintomas": sintomas,
        "nivel": nivel,
        "diagnostico": bloques.get("diagnostico", ""),
    }, None


def conectar():
    try:
        import psycopg2
    except ImportError:
        sys.exit("Falta psycopg2: instala las dependencias con 'pip install -r requirements.txt'.")
    return psycopg2.connect(
        host=os.getenv("DB_HOST", "localhost"),
        port=int(os.getenv("DB_PORT", "5432")),
        dbname=os.getenv("DB_NAME", "veterinaria_pet_clinic"),
        user=os.getenv("DB_USER", "postgres"),
        password=os.getenv("DB_PASSWORD", ""),
        connect_timeout=10,
    )


def exportar(ruta_salida):
    conexion = conectar()
    try:
        with conexion.cursor() as cursor:
            cursor.execute(CONSULTA_SQL)
            registros = cursor.fetchall()
    finally:
        conexion.close()

    filas, descartes = [], {}
    for registro in registros:
        fila, motivo = fila_desde_consulta(registro)
        if fila:
            filas.append(fila)
        else:
            descartes[motivo] = descartes.get(motivo, 0) + 1

    tmp = ruta_salida + ".tmp"
    with open(tmp, "w", encoding="utf-8", newline="") as f:
        escritor = csv.DictWriter(f, fieldnames=COLUMNAS)
        escritor.writeheader()
        escritor.writerows(filas)
    os.replace(tmp, ruta_salida)

    print(f"Consultas finalizadas leidas: {len(registros)}")
    print(f"Casos exportados: {len(filas)} -> {ruta_salida}")
    if descartes:
        print("Descartadas:", descartes)
    por_nivel = {}
    for fila in filas:
        por_nivel[fila["nivel"]] = por_nivel.get(fila["nivel"], 0) + 1
    if por_nivel:
        print("Por nivel:", por_nivel)
    return len(filas)


if __name__ == "__main__":
    load_dotenv(os.path.join(BASE_DIR, ".env"))
    parser = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    parser.add_argument("--salida", default=SALIDA_POR_DEFECTO, help="Ruta del CSV (por defecto casos_reales.csv)")
    exportar(parser.parse_args().salida)
