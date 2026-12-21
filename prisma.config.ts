import dotenv from "dotenv";
import { defineConfig } from "prisma/config";
import { options } from "./src/config/postgres.cjs";
import { SchemaAdapter } from "./prisma/schema-client.cjs";

export default defineConfig({
  schema: "prisma/schema.prisma",
  migrations: {
    path: "prisma/migrations",
  },
  experimental: { adapter: true },
  engine: "js",
  adapter: async () => {
    // Schema validation and client generation do not need database credentials.
    dotenv.config({ path: [".env", ".env.migration.local"], quiet: true });
    return new SchemaAdapter(options("migration"));
  },
});
