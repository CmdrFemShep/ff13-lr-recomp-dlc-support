#!/usr/bin/env node
'use strict';

// Local-only import of the nine inspected, user-supplied USA outfit packages.
// STFS layout/chain addressing follows the read-only definitions in Xenia:
// https://github.com/xenia-project/xenia/blob/master/src/xenia/vfs/devices/stfs_xbox.h
// https://github.com/xenia-project/xenia/blob/master/src/xenia/vfs/devices/stfs_container_device.cc
// Runtime headers reproduce ReXGlue SDK 546a082 ContentManager::InstallContent:
// original license bits are preserved, never invented or logged. No assets ship here.
const fs = require('node:fs');
const path = require('node:path');
const crypto = require('node:crypto');

const REPO = path.resolve(__dirname, '..');
const CONTENT = '0000000000000000/5351081B/';
const DEFAULT_OUTPUT = path.join(REPO, 'android/app/src/main/assets/owned_dlc');
const sha256 = data => crypto.createHash('sha256').update(data).digest('hex');
const sha1 = data => crypto.createHash('sha1').update(data).digest('hex');
function requireThat(ok, message) { if (!ok) throw new Error(message); }

function safeRelative(name) {
  requireThat(typeof name === 'string' && name.length > 0 && name.length < 512 &&
    !/[\\:\x00-\x1f\x7f]/.test(name) && !name.startsWith('/') &&
    name.split('/').every(s => s && s !== '.' && s !== '..' &&
      !/[. ]$/.test(s) && !/^(con|prn|aux|nul|com[1-9]|lpt[1-9])(?:\.|$)/i.test(s)),
  'Unsafe relative content path');
  return name;
}
function joinInside(root, relative) {
  safeRelative(relative);
  const result = path.resolve(root, ...relative.split('/'));
  requireThat(path.relative(root, result) && !path.relative(root, result).startsWith('..') &&
    !path.isAbsolute(path.relative(root, result)), 'Content path escapes output');
  return result;
}
function rejectLinkedAncestors(target) {
  for (let p = path.resolve(target);;) {
    let stat;
    try { stat = fs.lstatSync(p); }
    catch (error) { if (error.code !== 'ENOENT') throw error; }
    requireThat(!stat || !stat.isSymbolicLink(), 'Linked paths are not accepted');
    const parent = path.dirname(p);
    if (parent === p) break;
    p = parent;
  }
}
function readAll(fd, offset, count, size) {
  requireThat(Number.isSafeInteger(offset) && Number.isSafeInteger(count) &&
    offset >= 0 && count >= 0 && offset + count <= size, 'STFS read outside package');
  const data = Buffer.alloc(count);
  let got = 0;
  while (got < count) {
    const n = fs.readSync(fd, data, got, count - got, offset + got);
    requireThat(n > 0, 'Short STFS read');
    got += n;
  }
  return data;
}
function hashDescriptor(fd, size) {
  const hash = crypto.createHash('sha256');
  for (let offset = 0; offset < size; offset += 1024 * 1024)
    hash.update(readAll(fd, offset, Math.min(1024 * 1024, size - offset), size));
  return hash.digest('hex');
}

class Stfs {
  constructor(filename, spec) {
    rejectLinkedAncestors(filename);
    requireThat(fs.lstatSync(filename).isFile(), 'Expected a regular original STFS file');
    this.fd = fs.openSync(filename, fs.constants.O_RDONLY | (fs.constants.O_NOFOLLOW || 0));
    try {
      this.size = fs.fstatSync(this.fd).size;
      requireThat(this.size === spec.containerBytes, 'Original container size does not match manifest');
      requireThat(hashDescriptor(this.fd, this.size) === spec.containerSha256,
        'Original container SHA256 does not match manifest');
      this.h = this.read(0, 0xB000);
      const b = this.h;
      requireThat(b.toString('ascii', 0, 4) === 'LIVE', 'Only inspected LIVE outfit packages are supported');
      requireThat(b.readUInt32BE(0x344) === 2 && b.readUInt32BE(0x360) === 0x5351081B &&
        b.readUInt32BE(0x348) === spec.metadataVersion &&
        b.subarray(0x32c, 0x340).toString('hex').toUpperCase() === spec.headerContentId.toUpperCase() &&
        b.readUInt32BE(0x354).toString(16).padStart(8, '0') === spec.mediaId.toLowerCase() &&
        b.readUInt32BE(0x358).toString(16).padStart(8, '0') === spec.version.toLowerCase() &&
        b.readUInt32BE(0x35c).toString(16).padStart(8, '0') === spec.baseVersion.toLowerCase(),
      'STFS metadata does not match supported package');
      requireThat(b[0x379] === 0x24 && (b[0x37b] & 1) && b.readUInt32BE(0x3a9) === 0,
        'Only read-only STFS layout is supported');
      this.headAligned = Math.ceil(b.readUInt32BE(0x340) / 4096) * 4096;
      requireThat(this.headAligned >= 0xA000 && this.headAligned < this.size, 'Invalid STFS header size');
      this.tableCount = b.readUInt16LE(0x37c);
      this.tableBlock = b.readUIntLE(0x37e, 3);
      requireThat(this.tableCount > 0 && this.tableCount < 16384, 'Invalid STFS table count');
      this.tables = new Map();
    } catch (error) { fs.closeSync(this.fd); this.fd = undefined; throw error; }
  }
  close() { if (this.fd !== undefined) { fs.closeSync(this.fd); this.fd = undefined; } }
  read(offset, count) { return readAll(this.fd, offset, count, this.size); }
  validBlock(n) { requireThat(Number.isSafeInteger(n) && n >= 0 && n < 0xffffff, 'Invalid STFS block'); }
  dataOffset(n) {
    this.validBlock(n);
    let physical = n, level = 170;
    for (let i = 0; i < 3; ++i) {
      physical += Math.floor((n + level) / level);
      if (n < level) break;
      level *= 170;
    }
    return this.headAligned + physical * 4096;
  }
  hash(n) {
    this.validBlock(n);
    let physical = 0;
    if (n >= 170) {
      physical = Math.floor(n / 170) * 171 + Math.floor(n / 28900) + 1;
      if (n >= 28900) physical += 1;
    }
    const offset = this.headAligned + physical * 4096;
    if (!this.tables.has(offset)) this.tables.set(offset, this.read(offset, 4096));
    const table = this.tables.get(offset), slot = (n % 170) * 24;
    return {digest: table.subarray(slot, slot + 20).toString('hex'), next: table.readUIntBE(slot + 21, 3)};
  }
  block(n) {
    const data = this.read(this.dataOffset(n), 4096);
    requireThat(sha1(data) === this.hash(n).digest, 'STFS block SHA1 mismatch');
    return data;
  }
  list() {
    const entries = [], names = new Set(), visited = new Set();
    let n = this.tableBlock;
    for (let t = 0; t < this.tableCount; ++t) {
      requireThat(!visited.has(n), 'Cyclic STFS file table'); visited.add(n);
      const block = this.block(n);
      for (let offset = 0; offset < 4096; offset += 64) {
        if (!block[offset]) break;
        const length = block[offset + 40] & 63;
        requireThat(length > 0 && length <= 40, 'Invalid STFS entry name length');
        const nameBytes = block.subarray(offset, offset + length);
        requireThat([...nameBytes].every(b => b >= 0x20 && b <= 0x7e), 'Non-ASCII STFS entry name');
        const name = nameBytes.toString('ascii'), parent = block.readUInt16BE(offset + 50);
        // The supported garb packages contain exactly five flat, regular files.
        requireThat(parent === 65535 && !(block[offset + 40] & 128), 'Unexpected STFS directory');
        safeRelative(name);
        requireThat(!name.includes('/') && !names.has(name.toLowerCase()), 'Duplicate STFS entry');
        names.add(name.toLowerCase());
        entries.push({path: name, blocks: block.readUIntLE(offset + 41, 3),
          block: block.readUIntLE(offset + 47, 3), size: block.readUInt32BE(offset + 52)});
      }
      n = this.hash(n).next;
      if (t + 1 < this.tableCount) requireThat(n !== 0xffffff, 'Short STFS file table');
    }
    return entries;
  }
  copy(entry, target, expected) {
    requireThat(entry.size === expected.bytes && entry.blocks === Math.ceil(entry.size / 4096),
      'Extracted member size/block count differs from manifest');
    const out = fs.openSync(target, 'wx'), hash = crypto.createHash('sha256');
    let n = entry.block, left = entry.size, count = 0;
    const visited = new Set();
    try {
      while (left) {
        requireThat(n !== 0xffffff && !visited.has(n), 'Truncated/cyclic STFS file chain'); visited.add(n);
        const full = this.block(n), data = full.subarray(0, Math.min(left, 4096));
        for (let written = 0; written < data.length;) {
          const bytes = fs.writeSync(out, data, written, data.length - written);
          requireThat(bytes > 0, 'Short extracted file write'); written += bytes;
        }
        hash.update(data); left -= data.length; ++count; n = this.hash(n).next;
      }
      requireThat(count === entry.blocks && hash.digest('hex') === expected.sha256,
        'Extracted member SHA256 differs from manifest');
    } finally { fs.closeSync(out); }
  }
  unchanged(spec) {
    requireThat(fs.fstatSync(this.fd).size === this.size && hashDescriptor(this.fd, this.size) === spec.containerSha256,
      'Original container changed during extraction');
  }
}

function runtimeHeader(prefix, packageFilename) {
  // XCONTENT_DATA size 0x134; derived be<uint64_t> aligns at 0x138; aggregate size 0x148.
  // Match the SDK's mask reduction over the ORIGINAL STFS license records exactly.
  let mask = 0;
  for (let i = 0; i < 16; ++i) {
    const offset = 0x22c + i * 16;
    if (prefix.readUInt32BE(offset + 12)) mask = (mask | prefix.readUInt32BE(offset + 8)) >>> 0;
  }
  const header = Buffer.alloc(0x148 + (mask ? 4 : 0));
  header.writeUInt32BE(1, 0); header.writeUInt32BE(2, 4);
  const display = prefix.subarray(0x411, 0x511);
  let end = 0;
  while (end < 254 && display.readUInt16BE(end)) end += 2;
  if (end) display.copy(header, 8, 0, end);
  else Buffer.from(packageFilename, 'utf16le').swap16().copy(header, 8);
  header.write(packageFilename, 0x108, 42, 'ascii');
  header.writeBigUInt64BE(0n, 0x138); header.writeUInt32BE(0x5351081B, 0x140);
  if (mask) header.writeUInt32LE(mask, 0x148);
  return header;
}

function validateSpecs(manifest) {
  requireThat(manifest && Array.isArray(manifest.packages) && manifest.packages.length, 'Invalid DLC metadata manifest');
  const names = new Set();
  for (const p of manifest.packages) {
    requireThat(/^[0-9A-F]{42}$/.test(p.containerFilename) && !names.has(p.containerFilename) &&
      Number.isSafeInteger(p.containerBytes) && p.containerBytes >= 0xD000 &&
      /^[0-9a-f]{64}$/.test(p.containerSha256) && Array.isArray(p.files) && p.files.length,
    'Invalid supported package specification');
    names.add(p.containerFilename);
    const members = new Set();
    for (const f of p.files) {
      safeRelative(f.filename);
      requireThat(!f.filename.includes('/') && !members.has(f.filename.toLowerCase()) &&
        Number.isSafeInteger(f.bytes) && f.bytes >= 0 && /^[0-9a-f]{64}$/.test(f.sha256), 'Invalid supported member specification');
      members.add(f.filename.toLowerCase());
    }
  }
}
function supportedManifest() {
  const manifest = JSON.parse(fs.readFileSync(path.join(REPO, 'docs/dlc-usa-garbs-manifest.json'), 'utf8'));
  validateSpecs(manifest);
  requireThat(manifest.formatVersion === 1 && manifest.packages.length === 9 &&
    manifest.packages.reduce((n, p) => n + p.files.length, 0) === 45 &&
    manifest.baseGame.titleId === '5351081B', 'Unexpected supported DLC manifest');
  return manifest;
}
function discover(inputs, manifest) {
  const known = new Map(manifest.packages.map(p => [p.containerFilename, p]));
  const found = new Map(); let inspected = 0;
  function visit(filename, explicit, depth) {
    requireThat(++inspected <= 100000 && depth <= 64, 'Input directory search is too large/deep');
    rejectLinkedAncestors(filename);
    const stat = fs.lstatSync(filename);
    if (stat.isDirectory()) {
      for (const name of fs.readdirSync(filename).sort()) visit(path.join(filename, name), false, depth + 1);
    } else if (stat.isFile()) {
      const name = path.basename(filename).toUpperCase(), spec = known.get(name);
      if (spec) {
        const container = new Stfs(filename, spec);
        container.close();
        if (!found.has(name)) found.set(name, {filename, spec});
      } else if (explicit) {
        if (/\.(zip|7z|rar)$/i.test(filename)) throw new Error('Extract your own archive first; pass its original 42-hex-character STFS file or directory (ZIP/7z/RAR input is not supported)');
        throw new Error('Input is not one of the nine supported outfit containers');
      }
    } else throw new Error('Input contains a nonregular file');
  }
  for (const input of inputs) visit(path.resolve(input), true, 0);
  requireThat(found.size > 0, 'No supported original outfit containers found; extract outer archives first');
  return [...found.values()].sort((a, b) => a.spec.containerFilename.localeCompare(b.spec.containerFilename));
}
function census(root) {
  const rows = [];
  function walk(directory, relative) {
    for (const name of fs.readdirSync(directory).sort()) {
      const rel = relative ? relative + '/' + name : name, filename = joinInside(root, rel), stat = fs.lstatSync(filename);
      requireThat(!stat.isSymbolicLink(), 'Linked output files are not accepted');
      if (stat.isDirectory()) walk(filename, rel);
      else {
        requireThat(stat.isFile(), 'Output contains a nonregular file');
        rows.push({path: rel, size: stat.size, sha256: sha256(fs.readFileSync(filename))});
      }
    }
  }
  walk(root, ''); return rows.sort((a, b) => a.path.localeCompare(b.path));
}
function verifyTree(root, expected) {
  const got = census(root);
  requireThat(JSON.stringify(got) === JSON.stringify(expected), 'Existing/staged output differs; refusing overwrite');
  function directories(directory, relative) {
    for (const name of fs.readdirSync(directory)) {
      const rel = relative ? relative + '/' + name : name, filename = joinInside(root, rel);
      if (fs.lstatSync(filename).isDirectory()) {
        requireThat(expected.some(f => f.path.startsWith(rel + '/')), 'Unexpected output directory; refusing overwrite');
        directories(filename, rel);
      }
    }
  }
  directories(root, '');
}
function verifyPrepared(output, manifest = supportedManifest()) {
  validateSpecs(manifest);
  const root = path.resolve(output), manifestPath = path.join(root, 'manifest.json');
  rejectLinkedAncestors(manifestPath);
  requireThat(fs.lstatSync(root).isDirectory() && fs.lstatSync(manifestPath).isFile(), 'Expected an unlinked prepared DLC tree');
  requireThat(fs.statSync(manifestPath).size <= 65536, 'Prepared DLC manifest is too large');
  const bytes = fs.readFileSync(manifestPath), local = JSON.parse(bytes.toString('utf8'));
  requireThat(local && Object.keys(local).sort().join(',') === 'files,format' && local.format === 1 &&
    Array.isArray(local.files) && local.files.length > 0 && local.files.length <= 54 && local.files.length % 6 === 0,
  'Invalid prepared DLC manifest schema');
  const allowed = new Map();
  for (const p of manifest.packages) {
    for (const f of p.files) allowed.set(CONTENT + '00000002/' + p.containerFilename + '/' + f.filename,
      {package: p.containerFilename, size: f.bytes, sha256: f.sha256});
    allowed.set(CONTENT + 'Headers/00000002/' + p.containerFilename + '.header', {package: p.containerFilename, header: true});
  }
  const names = new Set(), counts = new Map();
  const rows = local.files.map(row => {
    requireThat(row && Object.keys(row).sort().join(',') === 'path,sha256,size', 'Invalid prepared DLC file row schema');
    safeRelative(row.path);
    const expected = allowed.get(row.path);
    requireThat(expected && !names.has(row.path.toLowerCase()) && Number.isSafeInteger(row.size) &&
      row.size > 0 && row.size <= 200 * 1024 * 1024 && /^[0-9a-f]{64}$/.test(row.sha256),
    'Unexpected or duplicate prepared DLC path/size/hash');
    requireThat(expected.header ? (row.size === 0x148 || row.size === 0x14c) :
      (row.size === expected.size && row.sha256 === expected.sha256), 'Prepared DLC member differs from supported manifest');
    names.add(row.path.toLowerCase()); counts.set(expected.package, (counts.get(expected.package) || 0) + 1);
    return {path: row.path, size: row.size, sha256: row.sha256};
  });
  requireThat([...counts.values()].every(n => n === 6), 'Prepared DLC selection is incomplete');
  rows.push({path: 'manifest.json', size: bytes.length, sha256: sha256(bytes)});
  rows.sort((a, b) => a.path.localeCompare(b.path));
  verifyTree(root, rows);
  return {packages: counts.size, files: local.files.length, bytes: local.files.reduce((sum, f) => sum + f.size, 0)};
}
function prepare({inputs, output = DEFAULT_OUTPUT, manifest = supportedManifest()}) {
  requireThat(Array.isArray(inputs) && inputs.length, 'Pass at least one --input');
  validateSpecs(manifest);
  const selected = discover(inputs, manifest), destination = path.resolve(output);
  rejectLinkedAncestors(destination);
  fs.mkdirSync(path.dirname(destination), {recursive: true});
  const lockPath = destination + '.lock', lock = fs.openSync(lockPath, 'wx');
  let stage;
  try {
    stage = fs.mkdtempSync(path.join(path.dirname(destination), '.' + path.basename(destination) + '.stage-'));
    for (const {filename, spec} of selected) {
      const container = new Stfs(filename, spec);
      try {
        const entries = container.list(), expected = new Map(spec.files.map(f => [f.filename, f]));
        requireThat(entries.length === expected.size && entries.every(e => expected.has(e.path)), 'STFS member set differs from supported package');
        const packageDir = joinInside(stage, CONTENT + '00000002/' + spec.containerFilename);
        fs.mkdirSync(packageDir, {recursive: true});
        for (const entry of entries) container.copy(entry, joinInside(packageDir, entry.path), expected.get(entry.path));
        const headerPath = joinInside(stage, CONTENT + 'Headers/00000002/' + spec.containerFilename + '.header');
        fs.mkdirSync(path.dirname(headerPath), {recursive: true});
        fs.writeFileSync(headerPath, runtimeHeader(container.h, spec.containerFilename), {flag: 'wx'});
        container.unchanged(spec);
      } finally { container.close(); }
    }
    const dataRows = census(stage);
    const manifestBytes = Buffer.from(JSON.stringify({format: 1, files: dataRows}, null, 2) + '\n');
    fs.writeFileSync(path.join(stage, 'manifest.json'), manifestBytes, {flag: 'wx'});
    const rows = [...dataRows, {path: 'manifest.json', size: manifestBytes.length, sha256: sha256(manifestBytes)}]
      .sort((a, b) => a.path.localeCompare(b.path));
    verifyTree(stage, rows);
    let reused = false;
    if (fs.existsSync(destination)) {
      requireThat(fs.lstatSync(destination).isDirectory() && !fs.lstatSync(destination).isSymbolicLink(), 'Output is not an unlinked directory');
      if (fs.readdirSync(destination).length) { verifyTree(destination, rows); reused = true; }
      else fs.rmdirSync(destination); // Only an observed empty directory; never recursively remove user output.
    }
    if (!reused) { fs.renameSync(stage, destination); stage = undefined; verifyTree(destination, rows); }
    return {packages: selected.length, files: dataRows.length, bytes: dataRows.reduce((sum, f) => sum + f.size, 0), reused};
  } finally {
    // This is only our mkdtemp sibling, never an input or preexisting output.
    try {
      if (stage) {
        const resolved = path.resolve(stage);
        requireThat(path.dirname(resolved) === path.dirname(destination) &&
          path.basename(resolved).startsWith('.' + path.basename(destination) + '.stage-') &&
          !fs.lstatSync(resolved).isSymbolicLink(), 'Unsafe staging cleanup target');
        fs.rmSync(resolved, {recursive: true, force: true});
      }
    } finally { fs.closeSync(lock); fs.unlinkSync(lockPath); }
  }
}

function main(args) {
  if (args[0] === '--verify-output') {
    requireThat(args.length === 2 && !args[1].startsWith('--'), 'Usage: --verify-output DIRECTORY (without --input)');
    const result = verifyPrepared(args[1]);
    console.log(`Verified ${result.packages} previously prepared outfit package(s), ${result.files} runtime files, ${result.bytes} bytes.`);
    return;
  }
  const inputs = []; let output = DEFAULT_OUTPUT;
  for (let i = 0; i < args.length; ++i) {
    if (args[i] === '--help' || args[i] === '-h') {
      console.log('Usage: node tools/prepare_owned_dlc.cjs --input OWN_STFS_OR_DIRECTORY [--input ...] [--output DIRECTORY]\n       node tools/prepare_owned_dlc.cjs --verify-output DIRECTORY\nOnly the nine manifest-pinned LIVE outfit packages are supported. Extract outer ZIP/7z/RAR archives first.\nOutput contains local game data and original runtime metadata; never upload or commit it.');
      return;
    }
    requireThat(args[i] === '--input' || args[i] === '--output', 'Unknown argument (use --help)');
    const flag = args[i]; requireThat(i + 1 < args.length && !args[i + 1].startsWith('--'), 'Missing argument value');
    if (flag === '--input') inputs.push(args[++i]); else output = args[++i];
  }
  const result = prepare({inputs, output});
  console.log(`Prepared ${result.packages} owned outfit package(s), ${result.files} runtime files, ${result.bytes} bytes${result.reused ? ' (existing exact staging verified)' : ''}.`);
}
if (require.main === module) {
  try { main(process.argv.slice(2)); }
  catch (error) { console.error('prepare_owned_dlc: ' + error.message); process.exitCode = 1; }
}
module.exports = {prepare, verifyPrepared, safeRelative, joinInside, runtimeHeader, Stfs, census, sha256, supportedManifest};
