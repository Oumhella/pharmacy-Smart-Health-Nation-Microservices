/** Test de fumée : chaque écran de chaque compte s'affiche sans erreur. */
import { act, cleanup, fireEvent, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import App from "./App";
import { COMPTES } from "./data";

afterEach(() => {
  cleanup();
  vi.useRealTimers();
});

async function connecter(nom: string) {
  vi.useFakeTimers({ shouldAdvanceTime: true });
  render(<App />);
  fireEvent.click(screen.getByText("Se connecter avec Smart Health ID"));
  fireEvent.click(screen.getByText(nom));
  const continuer = screen.queryByText("Continuer vers maCERT-Santé");
  if (continuer) fireEvent.click(continuer);
  await act(async () => {
    vi.advanceTimersByTime(1000);
  });
}

const navigation = () => Array.from(document.querySelectorAll<HTMLButtonElement>("nav .nav-item"));

describe("navigation", () => {
  for (const c of COMPTES) {
    it(`${c.nom} (${c.fonction}) : toutes les pages du menu`, async () => {
      await connecter(c.nom);
      expect(document.querySelector(".app-shell")).not.toBeNull();
      const libelles = navigation().map((b) => b.textContent);
      for (const l of libelles) {
        const bouton = navigation().find((b) => b.textContent === l)!;
        fireEvent.click(bouton);
        expect(document.querySelector(".page-title, .confirm-title")).not.toBeNull();
        expect(screen.queryByText("Accès refusé")).toBeNull();
      }
    });
  }

  it("analyste : chaque incident et chaque onglet", async () => {
    await connecter("Salma Benali");
    fireEvent.click(navigation().find((b) => b.textContent === "File des incidents")!);
    fireEvent.click(screen.getByRole("tab", { name: /Tous/ }));
    const numeros = Array.from(document.querySelectorAll("tbody tr td:first-child strong")).map((x) => x.textContent!);
    expect(numeros.length).toBeGreaterThanOrEqual(8);
    for (const n of numeros) {
      fireEvent.click(navigation().find((b) => b.textContent === "File des incidents")!);
      fireEvent.click(screen.getByRole("tab", { name: /Tous/ }));
      fireEvent.click(screen.getByText(n));
      for (const tab of Array.from(document.querySelectorAll<HTMLButtonElement>(".workspace-tabs button"))) {
        fireEvent.click(tab);
        expect(document.querySelector(".tab-content")).not.toBeNull();
      }
    }
  });

  it("RSSI : déclaration complète d'un incident", async () => {
    await connecter("Youssef Idrissi");
    fireEvent.click(navigation().find((b) => b.textContent === "Déclarer un incident")!);
    fireEvent.click(screen.getByText("Suivant"));
    expect(screen.getByText("Choisissez un type d’incident.")).toBeTruthy();
    fireEvent.click(screen.getByText("Rançongiciel"));
    fireEvent.click(screen.getByText("Suivant"));
    const champs = document.querySelectorAll<HTMLInputElement | HTMLTextAreaElement>(".form-card input, .form-card textarea");
    fireEvent.change(champs[0], { target: { value: "Postes chiffrés" } });
    fireEvent.change(champs[1], { target: { value: "2026-01-02T08:30" } });
    fireEvent.change(champs[2], { target: { value: "Accueil" } });
    fireEvent.change(champs[3], { target: { value: "Demande de rançon affichée" } });
    fireEvent.click(screen.getByText("Suivant"));
    fireEvent.click(screen.getByText("Suivant"));
    fireEvent.click(screen.getByRole("checkbox"));
    fireEvent.click(screen.getByText("Envoyer la déclaration"));
    expect(await screen.findByText("Votre incident a bien été déclaré")).toBeTruthy();
    expect(screen.getByText("INC-2026-0602")).toBeTruthy();
  });

  it("page de connexion affichée au démarrage", () => {
    render(<App />);
    expect(screen.getByText("Se connecter avec Smart Health ID")).toBeTruthy();
  });

  it("analyste : qualification d'un incident déclaré", async () => {
    await connecter("Salma Benali");
    fireEvent.click(navigation().find((b) => b.textContent === "File des incidents")!);
    fireEvent.click(screen.getByText("INC-2026-0596"));
    fireEvent.click(screen.getByText("Qualifier l’incident"));
    fireEvent.click(screen.getByText("Qualifier"));
    expect(screen.getByText("La justification est obligatoire.")).toBeTruthy();
    fireEvent.change(screen.getByPlaceholderText("Pourquoi ce type et cette gravité ?"), { target: { value: "Compte partagé confirmé" } });
    fireEvent.click(screen.getByText("Qualifier"));
    expect(document.querySelector(".head-badges")?.textContent).toContain("Qualifié");
  });

  const menu = (libelle: string) => fireEvent.click(navigation().find((b) => b.textContent === libelle)!);

  it("analyste : assignation à un autre analyste", async () => {
    await connecter("Salma Benali");
    menu("File des incidents");
    fireEvent.click(screen.getByText("INC-2026-0596"));
    fireEvent.click(screen.getByText("Assigner à un autre analyste"));
    fireEvent.click(screen.getByText("Omar Chraibi"));
    fireEvent.click(screen.getByRole("button", { name: "Assigner" }));
    expect(document.querySelector(".identity-list")?.textContent).toContain("Omar Chraibi");
  });

  it("RSSI : indicateurs limités à son établissement, sans export PDF", async () => {
    await connecter("Youssef Idrissi");
    menu("Indicateurs de l’établissement");
    expect(screen.getByText("Indicateurs de mon établissement")).toBeTruthy();
    expect(screen.queryByText("Incidents par établissement")).toBeNull();
    expect(screen.queryByText("Exporter le rapport (PDF)")).toBeNull();
  });

  it("listes paginées et supervision M2 de l'administratrice", async () => {
    await connecter("Salma Benali");
    menu("File des incidents");
    fireEvent.click(screen.getByRole("tab", { name: /Tous/ }));
    expect(screen.getByText(/1–10 sur [0-9]+ incidents/)).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: "Page suivante" }));
    expect(screen.getByText(/11–20 sur/)).toBeTruthy();
    cleanup();
    await connecter("Nadia El Mansouri");
    menu("Supervision M2");
    expect(screen.getByText("INC-2026-0590")).toBeTruthy();
  });
});
