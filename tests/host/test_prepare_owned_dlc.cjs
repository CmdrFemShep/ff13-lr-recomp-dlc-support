'use strict';
// Entirely generated fixtures: no game bytes, original metadata, keys or private paths.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const crypto = require('node:crypto');
const {prepare, verifyPrepared, safeRelative, runtimeHeader, Stfs, census, sha256, supportedManifest} =
  require('../../tools/prepare_owned_dlc.cjs');

const temp = fs.mkdtempSync(path.join(os.tmpdir(), 'lr-owned-dlc-test-'));
let assertions = 0;
function check(fn) { fn(); ++assertions; }
function rejects(fn, pattern) { check(() => assert.throws(fn, pattern)); }
function fixture(options = {}) {
  const filename = (options.name || 'A'.repeat(40) + '53');
  const names = ['identifier', 'filelist_p0000001img_e.x360.bin', 'filelist_p0000001scr_e.x360.bin',
    'white_p0000001img_e.x360.bin', 'white_p0000001scr_e.x360.bin'];
  const bodies = names.map((_, i) => Buffer.from('fixture-' + i));
  const header = Buffer.alloc(0xB000), table = Buffer.alloc(4096), hashTable = Buffer.alloc(4096);
  header.write('LIVE'); header.writeUInt32BE(0xB000, 0x340);
  header.writeUInt32BE(2, 0x344); header.writeUInt32BE(2, 0x348);
  header.writeUInt32BE(0x5351081B, 0x360); header[0x379] = 0x24; header[0x37b] = 1;
  header.writeUInt16LE(1, 0x37c); header.writeUIntLE(0, 0x37e, 3);
  Buffer.from(filename.slice(0, 40), 'hex').copy(header, 0x32c);
  Buffer.from('Synthetic Fixture', 'utf16le').swap16().copy(header, 0x411);
  // Synthetic source licenses: a flagged record and an unflagged record.
  header.writeUInt32BE(5, 0x22c + 8); header.writeUInt32BE(1, 0x22c + 12);
  header.writeUInt32BE(8, 0x23c + 8); header.writeUInt32BE(0, 0x23c + 12);
  const blocks = [];
  names.forEach((name, i) => {
    const offset = i * 64;
    table.write(name, offset); table[offset + 40] = name.length;
    table.writeUIntLE(1, offset + 41, 3); table.writeUIntLE(i + 1, offset + 47, 3);
    table.writeUInt16BE(65535, offset + 50); table.writeUInt32BE(bodies[i].length, offset + 52);
    const block = Buffer.alloc(4096); bodies[i].copy(block); blocks.push(block);
  });
  if (options.tableMutator) options.tableMutator(table);
  const dataBlocks = [table, ...blocks];
  dataBlocks.forEach((block, i) => {
    crypto.createHash('sha1').update(block).digest().copy(hashTable, i * 24);
    hashTable.writeUIntBE(0xffffff, i * 24 + 21, 3);
  });
  if (options.hashMutator) options.hashMutator(hashTable);
  const bytes = Buffer.concat([header, hashTable, ...dataBlocks]);
  const spec = {containerFilename: filename, containerBytes: bytes.length, containerSha256: sha256(bytes),
    metadataVersion: 2, headerContentId: filename.slice(0, 40), mediaId: '00000000', version: '00000000', baseVersion: '00000000',
    files: names.map((name, i) => ({filename: name, bytes: bodies[i].length, sha256: sha256(bodies[i])}))};
  const directory = fs.mkdtempSync(path.join(temp, 'input-')), input = path.join(directory, filename);
  fs.writeFileSync(input, bytes);
  return {input, directory, bytes, spec, manifest: {packages: [spec]}, header};
}
try {
  check(() => assert.equal(supportedManifest().packages.length, 9));
  for (const bad of ['', '../escape', '/absolute', 'a/../b', 'a//b', 'a\\b', 'C:drive', 'bad\0name', 'NUL', 'a/CON.txt', 'a/ending.'])
    rejects(() => safeRelative(bad), /Unsafe/);
  check(() => assert.equal(safeRelative('0000000000000000/5351081B/Headers/00000002/file.header'),
    '0000000000000000/5351081B/Headers/00000002/file.header'));

  const good = fixture(), output = path.join(temp, 'output');
  const result = prepare({inputs: [good.directory, good.input], output, manifest: good.manifest});
  check(() => assert.deepEqual(result, {packages: 1, files: 6, bytes: 45 + 332, reused: false}));
  const manifestBytes = fs.readFileSync(path.join(output, 'manifest.json'));
  const installed = JSON.parse(manifestBytes);
  check(() => assert.equal(installed.format, 1));
  check(() => assert.equal(installed.files.length, 6));
  check(() => assert.equal(installed.files.filter(f => f.path.includes('/Headers/')).length, 1));
  check(() => assert.equal(census(output).length, 7));
  check(() => assert.ok(installed.files.every(f => f.path.startsWith('0000000000000000/5351081B/') && /^[0-9a-f]{64}$/.test(f.sha256))));
  check(() => assert.deepEqual(runtimeHeader(good.header, good.spec.containerFilename).length, 0x14c));
  check(() => assert.equal(runtimeHeader(good.header, good.spec.containerFilename).readUInt32LE(0x148), 5));
  const noLicense = Buffer.from(good.header); noLicense.fill(0, 0x22c, 0x32c);
  check(() => assert.equal(runtimeHeader(noLicense, good.spec.containerFilename).length, 0x148));
  const again = prepare({inputs: [good.input], output, manifest: good.manifest});
  check(() => assert.equal(again.reused, true));
  check(() => assert.ok(fs.readFileSync(path.join(output, 'manifest.json')).equals(manifestBytes)));
  check(() => assert.deepEqual(verifyPrepared(output, good.manifest), {packages: 1, files: 6, bytes: 377}));
  const changedManifest = JSON.parse(manifestBytes);
  changedManifest.files[0].path = '../escape';
  fs.writeFileSync(path.join(output, 'manifest.json'), JSON.stringify(changedManifest));
  rejects(() => verifyPrepared(output, good.manifest), /Unsafe/);
  const wrongHashManifest = JSON.parse(manifestBytes);
  wrongHashManifest.files.find(f => !f.path.includes('/Headers/')).sha256 = '0'.repeat(64);
  fs.writeFileSync(path.join(output, 'manifest.json'), JSON.stringify(wrongHashManifest));
  rejects(() => verifyPrepared(output, good.manifest), /differs from supported/);
  const extraFieldManifest = JSON.parse(manifestBytes); extraFieldManifest.private = 'unexpected';
  fs.writeFileSync(path.join(output, 'manifest.json'), JSON.stringify(extraFieldManifest));
  rejects(() => verifyPrepared(output, good.manifest), /schema/);
  fs.writeFileSync(path.join(output, 'manifest.json'), manifestBytes);
  fs.writeFileSync(path.join(output, 'extra-file'), 'unexpected');
  rejects(() => verifyPrepared(output, good.manifest), /refusing overwrite/);
  fs.unlinkSync(path.join(output, 'extra-file'));
  check(() => assert.equal(verifyPrepared(output, good.manifest).packages, 1));
  fs.mkdirSync(path.join(output, 'unexpected-empty'));
  rejects(() => prepare({inputs: [good.input], output, manifest: good.manifest}), /Unexpected output directory/);
  fs.rmdirSync(path.join(output, 'unexpected-empty'));

  const file = installed.files[0];
  fs.appendFileSync(path.join(output, ...file.path.split('/')), 'changed');
  rejects(() => prepare({inputs: [good.input], output, manifest: good.manifest}), /refusing overwrite/);
  check(() => assert.ok(fs.readFileSync(path.join(output, ...file.path.split('/'))).subarray(-7).equals(Buffer.from('changed'))));
  check(() => assert.ok(!fs.existsSync(output + '.lock')));

  const corrupt = fixture(); fs.writeFileSync(corrupt.input, Buffer.alloc(corrupt.bytes.length));
  const absent = path.join(temp, 'must-stay-absent');
  rejects(() => prepare({inputs: [corrupt.input], output: absent, manifest: corrupt.manifest}), /SHA256/);
  check(() => assert.ok(!fs.existsSync(absent)));
  const wrongMember = fixture(); wrongMember.spec.files[0].sha256 = '0'.repeat(64);
  rejects(() => prepare({inputs: [wrongMember.input], output: absent, manifest: wrongMember.manifest}), /member SHA256/);
  check(() => assert.ok(!fs.existsSync(absent)));
  check(() => assert.ok(!fs.existsSync(absent + '.lock')));
  const changedTable = fixture({tableMutator: t => { t.write('../x', 0); t[40] = 4; }});
  rejects(() => prepare({inputs: [changedTable.input], output: absent, manifest: changedTable.manifest}), /Unsafe/);
  const duplicate = fixture({tableMutator: t => { t.fill(0, 64, 104); t.write('identifier', 64); t[104] = 10; }});
  rejects(() => prepare({inputs: [duplicate.input], output: absent, manifest: duplicate.manifest}), /Duplicate/);
  const corruptBlock = fixture({hashMutator: h => h.fill(0, 24, 44)});
  rejects(() => prepare({inputs: [corruptBlock.input], output: absent, manifest: corruptBlock.manifest}), /block SHA1/);
  const wrongCount = fixture({tableMutator: t => t.writeUIntLE(2, 41, 3)});
  rejects(() => prepare({inputs: [wrongCount.input], output: absent, manifest: wrongCount.manifest}), /size\/block count/);
  const zip = path.join(temp, 'own-archive.zip'); fs.writeFileSync(zip, 'synthetic non-archive');
  rejects(() => prepare({inputs: [zip], output: absent, manifest: good.manifest}), /Extract your own archive first/);
  const unknown = path.join(temp, 'B'.repeat(42)); fs.writeFileSync(unknown, 'synthetic');
  rejects(() => prepare({inputs: [unknown], output: absent, manifest: good.manifest}), /not one of/);

  const lockOutput = path.join(temp, 'locked'); fs.writeFileSync(lockOutput + '.lock', 'another writer');
  rejects(() => prepare({inputs: [good.input], output: lockOutput, manifest: good.manifest}), /EEXIST/);
  check(() => assert.equal(fs.readFileSync(lockOutput + '.lock', 'utf8'), 'another writer'));
  check(() => assert.ok(!fs.readdirSync(temp).some(n => n.includes('.stage-'))));
  console.log(`PASS prepare_owned_dlc: ${assertions} synthetic checks; no game fixtures or device calls.`);
} finally {
  // Exact mkdtemp subtree created above, checked before recursive test cleanup.
  const resolved = path.resolve(temp), parent = path.resolve(os.tmpdir());
  if (path.dirname(resolved) !== parent || !path.basename(resolved).startsWith('lr-owned-dlc-test-'))
    throw new Error('Unsafe test cleanup target');
  fs.rmSync(resolved, {recursive: true, force: true});
}
