import { writeFileSync } from "node:fs";
import { api, eventSchema } from "./spec.mjs";
for (const [name, data] of [
  ["openapi", api],
  ["events", eventSchema],
])
  writeFileSync(
    new URL("../../contracts/messaging/" + name + ".json", import.meta.url),
    JSON.stringify(data, null, 2) + "\n",
  );
