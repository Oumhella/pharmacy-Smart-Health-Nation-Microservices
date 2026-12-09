"use strict";
const { test } = require("node:test");
const assert = require("node:assert/strict");
require("../../main/resources/static/discharge/discharge-api.js");

test("demo lists fixtures and creates four pending steps without HTTP", async () => {
  let calls = 0;
  const api = globalThis.G5DischargeApi.createApi("mock", () => { calls++; throw new Error("unexpected HTTP"); });
  const initial = await api.getMyDischarges();
  assert.equal(initial.length, 4);
  const created = await api.createDischarge("ENC-001");
  assert.equal(created.workflow.status, "PREPARING");
  assert.equal(created.steps.length, 4);
  assert.deepEqual(new Set(created.steps.map(step => step.stepType)), new Set(["REPORT", "PRESCRIPTION", "MEDICAL_DECISION", "INSTRUCTIONS"]));
  assert.ok(created.steps.every(step => step.status === "PENDING"));
  assert.equal((await api.getDischargeContext(created.workflow.id)).patient.patientIns, "TEST-INS-001");
  await assert.rejects(api.createDischarge("ENC-001"), /ALREADY_EXISTS/);
  assert.equal(calls, 0);
});

test("API mode uses only backend and never falls back to fixtures", async () => {
  const calls = [];
  const api = globalThis.G5DischargeApi.createApi("api", async (path, options) => {
    calls.push([path, options]);
    if (path.includes("/my")) return { content: [] };
    throw new Error("backend unavailable");
  });
  assert.deepEqual(await api.getMyDischarges(), []);
  await assert.rejects(api.createDischarge("ENC-001"), /backend unavailable/);
  assert.deepEqual(JSON.parse(calls[1][1].body), { encounterId: "ENC-001" });
  await assert.rejects(api.getDischargeById(3), /backend unavailable/);
  assert.throws(() => globalThis.G5DischargeApi.createApi("invalid", () => {}));
});
