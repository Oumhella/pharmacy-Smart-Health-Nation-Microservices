"""Demo pharmacy locations kept code-compatible with Pharmacy Sentinel's registry."""

from typing import Any


def _province(code: str, label: str) -> dict[str, Any]:
    return {
        "code": code,
        "names": {"fr": f"{label} (démo)"},
        # Sentinel currently stores province-level territory codes only. Keep
        # the selected commune code stable until both groups adopt a commune catalog.
        "communes": ({"code": code, "names": {"fr": f"{label} (démo)"}},),
    }


PHARMACY_REFERENTIALS: tuple[dict[str, Any], ...] = (
    {
        "code": "RABAT-SALE-KENITRA",
        "names": {"fr": "Rabat-Salé-Kénitra (démo)"},
        "provinces": (_province("RAB", "Rabat"),),
    },
    {
        "code": "TANGER-TETOUAN-AL-HOCEIMA",
        "names": {"fr": "Tanger-Tétouan-Al Hoceïma (démo)"},
        "provinces": (_province("TET", "Tétouan"), _province("TNG", "Tanger")),
    },
    {
        "code": "CASABLANCA-SETTAT",
        "names": {"fr": "Casablanca-Settat (démo)"},
        "provinces": (_province("CAS", "Casablanca"),),
    },
    {
        "code": "FES-MEKNES",
        "names": {"fr": "Fès-Meknès (démo)"},
        "provinces": (_province("FES", "Fès"),),
    },
    {
        "code": "MARRAKECH-SAFI",
        "names": {"fr": "Marrakech-Safi (démo)"},
        "provinces": (_province("MAR", "Marrakech"),),
    },
)
