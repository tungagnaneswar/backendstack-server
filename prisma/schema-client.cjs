'use strict';
const { Client, types } = require('pg');
const { PrismaPg } = require('@prisma/adapter-pg');
const { ColumnTypeEnum } = require('@prisma/driver-adapter-utils');

// PostgreSQL catalog identifiers (name, OID 19) and flags (char, OID 18)
// arrive as strings. Prisma 6's adapter rejects both OIDs. Pass the strings
// through as text and restore the flag type expected by the schema engine.
const characterColumns = new WeakMap();
function catalogResult(result) {
  if (!result?.fields) return result;
  const flags = [];
  for (const [index, field] of result.fields.entries()) {
    if (field.dataTypeID === types.builtins.CHAR) flags.push(index);
    if (field.dataTypeID === 19 || field.dataTypeID === types.builtins.CHAR) {
      field.dataTypeID = types.builtins.TEXT;
    }
  }
  if (flags.length) characterColumns.set(result.rows, flags);
  return result;
}

class SchemaClient extends Client {
  query(config, values, callback) {
    if (config?.rowMode !== 'array') return super.query(...arguments);
    if (typeof callback === 'function') {
      return super.query(config, values, (err, result) => callback(err, catalogResult(result)));
    }
    return super.query(config, values).then(catalogResult);
  }
}

function withCatalogTypes(adapter) {
  const queryRaw = adapter.queryRaw.bind(adapter);
  adapter.queryRaw = async query => {
    const result = await queryRaw(query);
    for (const index of characterColumns.get(result.rows) ?? []) {
      result.columnTypes[index] = ColumnTypeEnum.Character;
    }
    return result;
  };
  return adapter;
}

class SchemaAdapter extends PrismaPg {
  constructor(settings) {
    super({ ...settings, Client: SchemaClient });
  }
  async connect() { return withCatalogTypes(await super.connect()); }
  async connectToShadowDb() { return withCatalogTypes(await super.connectToShadowDb()); }
}

module.exports = { SchemaAdapter };
