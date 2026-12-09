import { useEffect, useState } from "react";

// Même clé que space-selector-ui : le thème choisi sur la page de casting est conservé.
const THEME_KEY = "shn-theme";

export type Theme = "light" | "dark";

function themeInitial(): Theme {
  const enregistre = window.localStorage.getItem(THEME_KEY);
  if (enregistre === "light" || enregistre === "dark") return enregistre;
  return window.matchMedia("(prefers-color-scheme: dark)").matches ? "dark" : "light";
}

export function useTheme() {
  const [theme, setTheme] = useState<Theme>(themeInitial);

  useEffect(() => {
    document.documentElement.dataset.theme = theme;
    window.localStorage.setItem(THEME_KEY, theme);
  }, [theme]);

  const basculer = () => setTheme((courant) => (courant === "light" ? "dark" : "light"));
  return { theme, basculer };
}
