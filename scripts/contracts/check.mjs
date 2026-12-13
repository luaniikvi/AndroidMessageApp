import { readFileSync, readdirSync, existsSync } from "node:fs";
import { createRequire } from "node:module";
import assert from "node:assert/strict";
import { api, eventSchema } from "./spec.mjs";
const root = new URL("../../", import.meta.url),
  read = (p) => JSON.parse(readFileSync(new URL(p, root)));
assert.deepEqual(read("contracts/messaging/openapi.json"), api);
assert.deepEqual(read("contracts/messaging/events.json"), eventSchema);
const require = createRequire(
  new URL("server/src/messaging/package.json", root),
);
const Ajv = require("ajv");
const ajv = new Ajv({ strict: false });
require("ajv-formats")(ajv);
for (const group of ["common", "domain", "messaging"]) {
  const dir = new URL("contracts/" + group + "/", root);
  if (!existsSync(dir)) continue;
  for (const path of readdirSync(dir, { recursive: true }).filter((x) =>
    x.endsWith(".json"),
  )) {
    const data = JSON.parse(
      readFileSync(new URL(path.replaceAll("\\", "/"), dir)),
    );
    if (data.openapi) {
      assert.ok(data.paths);
      for (const ops of Object.values(data.paths))
        for (const op of Object.values(ops)) assert.ok(op.responses);
    } else if (data.$schema || data.oneOf) assert.ok(ajv.validateSchema(data));
  }
}
const defs = api.components.schemas;
ajv.addSchema({ $id: "urn:n2:api", components: { schemas: defs } });
const validateEvent = ajv.compile(eventSchema);
for (const example of read("contracts/fixtures/messaging/responses.json")) {
  const schema = api.paths[example.route][example.method].responses[
    example.status
  ]?.content["application/json"].schema ?? {
    $ref: "#/components/schemas/Error",
  };
  const v = ajv.compile(
    JSON.parse(
      JSON.stringify(schema).replaceAll(
        "#/components/",
        "urn:n2:api#/components/",
      ),
    ),
  );
  assert.ok(v(example.body), JSON.stringify(v.errors));
}
for (const e of read("contracts/fixtures/messaging/events.json"))
  assert.ok(validateEvent(e), JSON.stringify(validateEvent.errors));
console.log("Validated messaging contracts and fixtures");
