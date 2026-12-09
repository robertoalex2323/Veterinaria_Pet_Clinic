"""
Variables de entrada compartidas por el entrenamiento (train_model.py) y la API (app.py).

Vive en un modulo aparte porque el .pkl guarda una referencia a estas funciones:
si estuvieran en train_model.py (ejecutado como __main__), app.py no podria cargar el modelo.

Cada registro clinico es un dict:
    {"especie": str, "edad": float|None, "peso": float|None, "temperatura": float|None,
     "frecuencia_cardiaca": float|None, "frecuencia_respiratoria": float|None, "sintomas": str}
"""

import math
import unicodedata

import numpy as np

ESPECIES = ("Perro", "Gato", "Ave", "Conejo", "Exotico")

# Rangos de referencia en reposo (adulto) por especie: temperatura (C), FC (lpm), FR (rpm).
# Fuentes habituales de medicina veterinaria; "Exotico" agrupa roedores pequenos, hurones y
# reptiles, por eso su rango es amplio y poco informativo.
RANGOS_NORMALES = {
    "Perro":   {"temperatura": (37.5, 39.2), "frecuencia_cardiaca": (60, 140),  "frecuencia_respiratoria": (10, 30)},
    "Gato":    {"temperatura": (38.0, 39.2), "frecuencia_cardiaca": (140, 220), "frecuencia_respiratoria": (20, 30)},
    "Ave":     {"temperatura": (40.0, 42.0), "frecuencia_cardiaca": (150, 350), "frecuencia_respiratoria": (15, 45)},
    "Conejo":  {"temperatura": (38.5, 40.0), "frecuencia_cardiaca": (180, 300), "frecuencia_respiratoria": (30, 60)},
    "Exotico": {"temperatura": (36.0, 39.5), "frecuencia_cardiaca": (100, 450), "frecuencia_respiratoria": (20, 120)},
}

VITALES = ("temperatura", "frecuencia_cardiaca", "frecuencia_respiratoria")

_SINONIMOS_ESPECIE = (
    ("Perro", ("perro", "perra", "perrito", "canino", "cachorro", "can")),
    ("Gato", ("gato", "gata", "gatito", "felino", "michi")),
    ("Ave", ("ave", "loro", "periquito", "canario", "cacatua", "agaporni", "psitac", "pajaro", "paloma", "gallina", "pollo")),
    ("Conejo", ("conejo", "coneja", "gazapo", "lagomorfo")),
    ("Exotico", ("exotico", "hamster", "cobayo", "cuy", "huron", "tortuga", "iguana", "reptil", "serpiente",
                 "erizo", "chinchilla", "raton", "rata", "gecko", "roedor")),
)


def _sin_acentos(texto):
    texto = unicodedata.normalize("NFD", str(texto or ""))
    return "".join(c for c in texto if unicodedata.category(c) != "Mn").lower().strip()


def normalizar_especie(valor):
    """Devuelve una de ESPECIES, o "" si no se reconoce (el modelo lo trata como especie desconocida)."""
    texto = _sin_acentos(valor)
    if not texto:
        return ""
    for especie, claves in _SINONIMOS_ESPECIE:
        if any(texto == c or texto.startswith(c) for c in claves):
            return especie
    return ""


def a_numero(valor):
    """Convierte '38,5', '38.5', 38.5 o '' a float o None."""
    if valor is None:
        return None
    if isinstance(valor, (int, float)):
        return None if (isinstance(valor, float) and math.isnan(valor)) else float(valor)
    texto = str(valor).strip().replace(",", ".")
    if not texto:
        return None
    try:
        numero = float(texto)
    except ValueError:
        return None
    return None if math.isnan(numero) else numero


def construir_registro(especie, edad=None, peso=None, temperatura=None,
                       frecuencia_cardiaca=None, frecuencia_respiratoria=None, sintomas=""):
    return {
        "especie": normalizar_especie(especie),
        "edad": a_numero(edad),
        "peso": a_numero(peso),
        "temperatura": a_numero(temperatura),
        "frecuencia_cardiaca": a_numero(frecuencia_cardiaca),
        "frecuencia_respiratoria": a_numero(frecuencia_respiratoria),
        "sintomas": str(sintomas or ""),
    }


def desviacion_vital(especie, nombre, valor):
    """
    Distancia del valor al rango normal de la especie, en "anchos de medio rango":
    0 = dentro del rango, +1 = por encima tanto como mide medio rango, -1 = por debajo.
    """
    if valor is None:
        return 0.0
    bajo, alto = RANGOS_NORMALES.get(especie or "Perro")[nombre]
    medio_ancho = (alto - bajo) / 2.0 or 1.0
    if valor > alto:
        return (valor - alto) / medio_ancho
    if valor < bajo:
        return (valor - bajo) / medio_ancho
    return 0.0


# --------------------------------------------------------------------------------------
# Transformadores usados dentro del Pipeline (FunctionTransformer)
# --------------------------------------------------------------------------------------

def extraer_texto(registros):
    """Texto libre + especie como token, para el TF-IDF."""
    salida = []
    for r in registros:
        especie = r.get("especie") or "desconocida"
        salida.append(f"especie_{especie.lower()} {r.get('sintomas', '')}")
    return salida


NOMBRES_NUMERICOS = (
    [f"es_{e.lower()}" for e in ESPECIES]
    + ["edad_log", "edad_falta", "peso_log", "peso_falta"]
    + [f"{v}_desv" for v in VITALES]
    + [f"{v}_alta" for v in VITALES]
    + [f"{v}_baja" for v in VITALES]
    + [f"{v}_falta" for v in VITALES]
)


def extraer_numericos(registros):
    """Matriz numerica: especie one-hot, edad, peso y signos vitales relativos al rango de la especie."""
    filas = []
    for r in registros:
        especie = r.get("especie") or ""
        fila = [1.0 if especie == e else 0.0 for e in ESPECIES]

        for campo in ("edad", "peso"):
            valor = r.get(campo)
            fila += [math.log1p(max(valor, 0.0)) if valor is not None else 0.0, 1.0 if valor is None else 0.0]

        desvios = [desviacion_vital(especie or "Perro", v, r.get(v)) for v in VITALES]
        fila += desvios
        fila += [max(d, 0.0) for d in desvios]
        fila += [max(-d, 0.0) for d in desvios]
        fila += [1.0 if r.get(v) is None else 0.0 for v in VITALES]
        filas.append(fila)
    return np.asarray(filas, dtype=float)


def alertas_signos_vitales(registro):
    """
    Lectura clinica de los signos vitales frente al rango de la especie.
    Devuelve (lista de alertas legibles, gravedad maxima 0-3).
    """
    especie = registro.get("especie") or ""
    if not especie:
        return [], 0
    etiquetas = {
        "temperatura": ("Temperatura", "C", "hipertermia", "hipotermia"),
        "frecuencia_cardiaca": ("Frecuencia cardiaca", "lpm", "taquicardia", "bradicardia"),
        "frecuencia_respiratoria": ("Frecuencia respiratoria", "rpm", "taquipnea", "bradipnea"),
    }
    alertas, gravedad = [], 0
    for vital, (nombre, unidad, alto_txt, bajo_txt) in etiquetas.items():
        valor = registro.get(vital)
        if valor is None:
            continue
        d = desviacion_vital(especie, vital, valor)
        if d == 0:
            continue
        bajo, alto = RANGOS_NORMALES[especie][vital]
        nivel = 3 if abs(d) >= 1.5 else 2 if abs(d) >= 0.6 else 1
        gravedad = max(gravedad, nivel)
        intensidad = {1: "leve", 2: "marcada", 3: "severa"}[nivel]
        valor_txt = f"{valor:g}"
        alertas.append({
            "signo": nombre,
            "valor": valor_txt + " " + unidad,
            "rango": f"{bajo:g}-{alto:g} {unidad}",
            "lectura": f"{alto_txt if d > 0 else bajo_txt} {intensidad}",
            "gravedad": nivel,
        })
    return alertas, gravedad
