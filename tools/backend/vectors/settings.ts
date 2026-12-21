import { createHash } from 'node:crypto'
import assert from 'node:assert/strict'
import {
  Aes, AesCbcFacade, AeadFacade, KeyEncryption, Randomizer,
  SymmetricCipherFacade, SymmetricCipherUtils, SymmetricKeyDeriver,
  SymmetricEncryptionScheme, uint8ArrayToKey, keyToUint8Array,
} from '@tutao/crypto'
import { IncomingServerJson } from '@release/src/platform-kit/instance-pipeline/TypeMapper'
import { InstancePipeline } from '@release/src/platform-kit/instance-pipeline/InstancePipeline'
import { ClientModelInfo, ClientOnlyTypeModelResolver } from '@release/src/platform-kit/instance-pipeline/EntityFunctions'
import { EntityRestClient } from '@release/src/platform-kit/network/EntityRestClient'
import * as types from '@tutao/entities/tutanota'
import tutanota from '@release/src/entities/tutanota/TypeModels.js'
import sys from '@release/src/entities/sys/TypeModels.js'
import storage from '@release/src/entities/storage/TypeModels.js'
import { Mode, PaymentSetup } from '@tutao/app-env'
Object.assign(globalThis, { env: { mode: Mode.Test, paymentSetup: PaymentSetup.None, platformId: null, dist: false,
  staticUrl: null, versionNumber: '366.261105.0', timeout: 1000, domainConfigs: {}, networkDebugging: false,
  clientName: null, integrationPlatform: null, shadowDomAppRoot: null } })

// Same byte stream as patches.ts: SHA-256(seed || big-endian u32 counter).
class TestRandomizer extends Randomizer {
  private counter = 0
  private remaining = Buffer.alloc(0)
  readonly calls: number[] = []
  constructor(private readonly seed: string) { super() }
  override generateRandomData(size: number): Uint8Array {
    this.calls.push(size)
    while (this.remaining.length < size) {
      const counter = Buffer.alloc(4)
      counter.writeUInt32BE(this.counter++)
      this.remaining = Buffer.concat([this.remaining, createHash('sha256').update(this.seed).update(counter).digest()])
    }
    const result = new Uint8Array(this.remaining.subarray(0, size))
    this.remaining = this.remaining.subarray(size)
    return result
  }
  offset() { return this.calls.reduce((sum, size) => sum + size, 0) }
}
const modelInfo = new ClientModelInfo()
for (const [app, clientModel, version] of [['tutanota', tutanota, 117], ['sys', sys, 157], ['storage', storage, 15]] as const) {
  modelInfo.registerApp({ app, clientModel, modelInfo: { version } })
}
const resolver = new ClientOnlyTypeModelResolver(modelInfo)
const hex = (b: Uint8Array) => Buffer.from(b).toString('hex')

// Signature.ts, AddInboxRuleDialog.ts:92-114 and OwnMailAddressNameChanger.ts:19-30 change the properties, then
// EntityRestClient.ts:690-720 sends the difference as one PATCH.
const ruleA = () => types.createInboxRule({ _id: 'rule-a', type: '0', value: 'news@example.invalid',
  targetFolder: ['test-folder-list', 'test-archive'], excludeFromSpamFilter: false })
const ruleB = () => types.createInboxRule({ _id: 'rule-b', type: '4', value: '/Rechnung λ/i',
  targetFolder: ['test-folder-list', 'test-custom'], excludeFromSpamFilter: true })
const alias = () => types.createMailAddressProperties({ _id: 'name-a', mailAddress: 'alias@example.invalid', senderName: 'Old λ' })
const properties = () => types.createTutanotaProperties({
  _id: [null, 'test-properties'], _permissions: 'test-permissions', _format: '0', _ownerGroup: 'test-user-group',
  userEncEntropy: null, notificationMailLanguage: null, defaultSender: null, defaultUnconfidential: false,
  customEmailSignature: '', emailSignatureType: '0', noAutomaticContacts: false, sendPlaintextOnly: false,
  lastSeenAnnouncement: '0', userKeyVersion: null, defaultLabelCreated: false,
  lastPushedMail: null, imapSyncConfig: [], inboxRules: [ruleA()],
} as any)
const mailbox = () => types.createMailboxProperties({
  _id: [null, 'test-mailbox-properties'], _permissions: 'test-permissions', _format: '0', _ownerGroup: 'test-mail-group',
  reportMovedMails: '0', mailAddressProperties: [alias()], inboxRuleOrder: [],
} as any)
type Change = { name: string, typeRef: any, make: () => any, change: (instance: any) => void, apply: (stored: any, body: any) => void }
const changes: Change[] = [
  { name: 'signature', typeRef: types.TutanotaPropertiesTypeRef, make: properties,
    change: p => { p.emailSignatureType = '1'; p.customEmailSignature = '<div>Grüße λ<br><b>Velin</b></div>'; p.defaultSender = 'alias@example.invalid' },
    apply: (stored, body) => { for (const patch of body['2616']) stored[patch['2570']] = patch['2571'] } },
  { name: 'add-rule', typeRef: types.TutanotaPropertiesTypeRef, make: properties,
    change: p => { p.inboxRules = [...p.inboxRules, ruleB()] },
    apply: (stored, body) => { stored['578'] = [...stored['578'], ...JSON.parse(body['2616'][0]['2571'])] } },
  { name: 'remove-rule', typeRef: types.TutanotaPropertiesTypeRef, make: properties,
    change: p => { p.inboxRules = [] },
    apply: (stored, body) => { const ids = JSON.parse(body['2616'][0]['2571']); stored['578'] = stored['578'].filter((r: any) => !ids.includes(r['574'])) } },
  { name: 'rename-sender', typeRef: types.MailboxPropertiesTypeRef, make: mailbox,
    change: p => { p.mailAddressProperties[0].senderName = 'New λ' },
    apply: (stored, body) => {
      const [association, id, attribute] = body['2616'][0]['2570'].split('/')
      stored[association].find((a: any) => a['1264'] === id)[attribute] = body['2616'][0]['2571']
    } },
  { name: 'add-sender', typeRef: types.MailboxPropertiesTypeRef, make: mailbox,
    change: p => { p.mailAddressProperties = [...p.mailAddressProperties,
      types.createMailAddressProperties({ _id: 'name-b', mailAddress: 'primary@example.invalid', senderName: 'Primary λ' })] },
    apply: (stored, body) => { stored['1267'] = [...stored['1267'], ...JSON.parse(body['2616'][0]['2571'])] } },
]
const vectors = []
for (const scheme of [SymmetricEncryptionScheme.AesCbc, SymmetricEncryptionScheme.Aead]) for (const c of changes) {
  const name = scheme === SymmetricEncryptionScheme.AesCbc ? 'aes-cbc' : 'aead'
  const seed = `velin-settings-${c.name}-${name}-v1`
  const random = new TestRandomizer(seed)
  const utils = new SymmetricCipherUtils(random)
  const cipher = new SymmetricCipherFacade(new AesCbcFacade(), new AeadFacade(utils), new SymmetricKeyDeriver(), utils)
  const keyEncryption = new KeyEncryption(cipher, new Aes(cipher))
  const sessionKey = uint8ArrayToKey(Uint8Array.from({ length: 32 }, (_, i) => i + 32))
  const current = { object: uint8ArrayToKey(Uint8Array.from({ length: 32 }, (_, i) => i)), version: 5 }
  const historical = { object: uint8ArrayToKey(Uint8Array.from({ length: 32 }, (_, i) => i + 64)), version: 3 }
  const kdfNonce = scheme === SymmetricEncryptionScheme.Aead ? Uint8Array.from({ length: 32 }, (_, i) => i + 128) : null
  const keyCalls: string[] = []
  const loader = {
    keyEncryption,
    getCurrentSymGroupKey: async (group: string) => { keyCalls.push(`current:${group}`); return current },
    loadSymGroupKey: async (group: string, version: number) => {
      keyCalls.push(`historical:${group}:${version}`)
      if (version === current.version) return current.object
      assert.equal(version, historical.version)
      return historical.object
    },
  }
  const auth = { getDefaultSymmetricEncryptionScheme: () => scheme,
    createAuthHeaders: () => ({ accessToken: 'test-token' }),
    isFullyLoggedIn: () => true,
    getLoggedInUser: () => { throw new Error('Unexpected user lookup') },
    getCurrentUserGroupKey: () => { throw new Error('Unexpected user-group key lookup') },
    setLeaderStatus: () => { throw new Error('Unexpected event bus state') },
    getUserGroupId: () => { throw new Error('Unexpected user-group ID lookup') } }
  const pipeline = new InstancePipeline(resolver, () => loader, cipher, auth, () => ({ makeInstanceKeyProvider: async () => null }), random, keyEncryption)
  const instance = c.make()
  instance._ownerEncSessionKey = keyEncryption.encryptKey(historical.object, sessionKey)
  instance._ownerKeyVersion = String(historical.version)
  instance._kdfNonce = kdfNonce
  // The stored instance uses its session key for every value, as the server created it.
  const stored = (await pipeline.mapAndEncrypt(c.typeRef, instance, sessionKey)).getJsonRepresentation()
  const serverModel = await resolver.resolveServerTypeReference(c.typeRef)
  const loaded = await pipeline.decryptAndMap<any>(IncomingServerJson.expectSingleInstance(stored, serverModel), sessionKey)
  c.change(loaded)

  // Record each attribute encryption with the random offset before it, to find the patched values.
  const encryptions: { offset: number, ciphertext: string }[] = []
  for (const method of ['encryptBytes', 'encryptBytesWithAead'] as const) {
    const original = cipher[method].bind(cipher)
    ;(cipher as any)[method] = (...args: unknown[]) => {
      const offset = random.offset()
      const result = (original as any)(...args)
      encryptions.push({ offset, ciphertext: Buffer.from(result).toString('base64') })
      return result
    }
  }
  const requests: { path: string, method: string, headers: Record<string, string>, body: string }[] = []
  const rest = { request: async (path: string, method: string, options: any) => {
    requests.push({ path, method, headers: options.headers, body: options.body.payload })
    return null
  } }
  const crypto = {
    getCurrentSymGroupKey: async (group: string) => { keyCalls.push(`current:${group}`); return current },
    postUpdateKdfNonceService: async () => { throw new Error('Unexpected kdf nonce request') },
  }
  const client = new EntityRestClient(auth as any, rest as any, () => crypto as any, pipeline, null as any, resolver,
    () => ({ resolveSessionKeyWithOwnerKeyProvider: async () => sessionKey }) as any, null as any, utils)
  await client.update(loaded)
  assert.equal(requests.length, 1)
  const [request] = requests
  const body = JSON.parse(request.body)
  // Every encrypted value in the patch comes from one recorded encryption.
  const values = []
  for (const patch of body['2616']) {
    const parsed = patch['2569'] === '1' ? null : (() => { try { return JSON.parse(patch['2571']) } catch { return null } })()
    const texts = Array.isArray(parsed) ? parsed.flatMap((agg: any) => Object.values(agg)) : [patch['2571']]
    for (const text of texts) {
      const found = encryptions.find(e => e.ciphertext === text)
      if (found) values.push({ ciphertext: found.ciphertext, offset: found.offset })
    }
  }

  // The server applies the patch. The release pipeline must read the result.
  const patched = JSON.parse(stored)
  c.apply(patched, body)
  const reread = await pipeline.decryptAndMap<any>(IncomingServerJson.expectSingleInstance(JSON.stringify(patched), serverModel), sessionKey)
  const expected = c.make()
  c.change(expected)
  if (c.typeRef === types.TutanotaPropertiesTypeRef) {
    for (const field of ['emailSignatureType', 'customEmailSignature', 'defaultSender']) assert.equal(reread[field], expected[field])
    assert.deepEqual(reread.inboxRules.map((r: any) => [r._id, r.type, r.value, r.targetFolder, r.excludeFromSpamFilter]),
      expected.inboxRules.map((r: any) => [r._id, r.type, r.value, r.targetFolder, r.excludeFromSpamFilter]))
  } else {
    assert.deepEqual(reread.mailAddressProperties.map((a: any) => [a._id, a.mailAddress, a.senderName]),
      expected.mailAddressProperties.map((a: any) => [a._id, a.mailAddress, a.senderName]))
  }
  assert.deepEqual(reread._errors ?? {}, {})

  vectors.push({ scheme: name, seed, change: c.name, values,
    sessionKeyHex: hex(keyToUint8Array(sessionKey)), currentGroupKeyHex: hex(keyToUint8Array(current.object)),
    currentGroupKeyVersion: current.version, historicalGroupKeyHex: hex(keyToUint8Array(historical.object)),
    historicalGroupKeyVersion: historical.version, kdfNonceHex: kdfNonce == null ? null : hex(kdfNonce), keyCalls,
    path: request.path, method: request.method, headers: { ...request.headers, accessToken: undefined },
    body: request.body, stored, patched: JSON.stringify(patched) })
}
export const output = { upstreamCommit: '332e57461cdc4fe4a4ad9bdc8555f56df02931c0', vectors }
