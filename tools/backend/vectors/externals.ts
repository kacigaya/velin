import { argon2Sync } from 'node:crypto'
import assert from 'node:assert/strict'
import { TestRandomizer, resolver } from './drafts'
import { Aes, AesCbcFacade, AeadFacade, Bcrypt, CryptoWrapper, KeyEncryption, SymmetricCipherFacade, SymmetricCipherUtils,
  SymmetricKeyDeriver, SymmetricEncryptionScheme, deriveInstanceKey, uint8ArrayToKey, keyToUint8Array } from '@tutao/crypto'
import { MailFacade } from '@release/src/applications/common/api/worker/facades/lazy/MailFacade'
import { InstancePipeline } from '@release/src/platform-kit/instance-pipeline/InstancePipeline'
import { ARGON2ID_ITERATIONS, ARGON2ID_KEY_LENGTH, ARGON2ID_MEMORY_IN_KiB, ARGON2ID_PARALLELISM } from '@release/src/platform-kit/crypto/hashes/Argon2id/Argon2id'
import { NotFoundError } from '@tutao/rest-client/error'
import * as types from '@tutao/entities/tutanota'

const hex = (value: Uint8Array) => Buffer.from(value).toString('hex')
const key = (length: number, fill: number) => uint8ArrayToKey(new Uint8Array(length).fill(fill))
// The release Argon2id is WebAssembly. Node supplies the same function with the release parameters.
const argon2 = (passphrase: string, salt: Uint8Array) => uint8ArrayToKey(new Uint8Array(argon2Sync('argon2id', {
  message: passphrase, nonce: salt, parallelism: ARGON2ID_PARALLELISM, tagLength: ARGON2ID_KEY_LENGTH,
  memory: ARGON2ID_MEMORY_IN_KiB, passes: ARGON2ID_ITERATIONS })))

const cases = [
  { name: 'new-external-with-internal', confidential: true, legacy: false, sendAt: '1767261600000', allowUndo: true },
  { name: 'new-external-legacy-keys', confidential: true, legacy: true, sendAt: null, allowUndo: false },
  { name: 'non-confidential', confidential: false, legacy: false, sendAt: null, allowUndo: true },
]
const vectors = []
for (const c of cases) {
  const seed = `velin-external-${c.name}-v1`
  const random = new TestRandomizer(seed)
  const ids = new TestRandomizer(`${seed}-ids`)
  const utils = new SymmetricCipherUtils(random)
  const cipher = new SymmetricCipherFacade(new AesCbcFacade(), new AeadFacade(utils), new SymmetricKeyDeriver(), utils)
  const keyEncryption = new KeyEncryption(cipher, new Aes(cipher))
  const wrapper = new CryptoWrapper(utils, new Aes(cipher), keyEncryption, null as never)
  const pipeline = new InstancePipeline(resolver, () => { throw new Error('Unexpected key load') }, cipher,
    { getDefaultSymmetricEncryptionScheme: () => SymmetricEncryptionScheme.Aead }, () => { throw new Error('Unexpected instance key') }, ids, keyEncryption)
  const userGroupKey = { object: key(c.legacy ? 16 : 32, 3), version: c.legacy ? 0 : 4 }
  const mailGroupKey = { object: key(c.legacy ? 16 : 32, 5), version: c.legacy ? 0 : 6 }
  const sessionKey = key(32, 19)
  const fileKey = key(32, 23)
  const file = { _id: ['file-list', 'file'] }
  const posts: { service: string, wireJson: string }[] = []
  const facade = new MailFacade(
    { getLoggedInUser: () => ({ userGroup: { group: 'user-group' } }), getUserGroupId: () => 'user-group',
      getGroupId: () => 'mail-group', getCurrentUserGroupKey: () => userGroupKey } as never,
    { loadRoot: async (typeRef: { typeId: number }) => typeRef.typeId === types.TutanotaPropertiesTypeRef.typeId
        ? { sendPlaintextOnly: false } : { externalUserReferences: 'external-references' },
      load: async (typeRef: { typeId: number }) => {
        if (typeRef.typeId === types.FileTypeRef.typeId) return file
        throw new NotFoundError('external user reference')
      } } as never,
    { resolveSessionKey: async (instance: unknown) => instance === file ? fileKey : sessionKey,
      encryptBucketKeyForInternalRecipientMailAddress: async (_sender: string, _bucket: unknown, address: string) => ({
        pubEncRecipientKeyData: { recipientIdentifier: address, recipientIdentifierType: '0', pubEncSymKey: new Uint8Array(256).fill(11),
          recipientKeyVersion: '0', senderKeyVersion: null, protocolVersion: '0' } }) } as never,
    wrapper,
    { execute: async (service: { name: string, inTypeRef: unknown }, data: object) => {
      const wire = await pipeline.mapAndEncrypt(service.inTypeRef as never, data as never, null)
      posts.push({ service: service.name, wireJson: wire.getJsonRepresentation() })
      return { sendJob: ['send-job-list', 'send-job'] }
    } } as never,
    null as never, null as never,
    { deriveUserPassphraseKey: async ({ passphrase, salt }: { passphrase: string, salt: Uint8Array }) => argon2(passphrase, salt) } as never,
    { getCurrentSymGroupKey: async (group: string) => { assert.equal(group, 'mail-group'); return mailGroupKey } } as never,
    null as never,
    { deriveInstanceKey } as never,
    random, utils, new Aes(cipher), keyEncryption, new Bcrypt(random),
  )
  ;(facade as unknown as { _getMailGroupIdForMailAddress: () => Promise<string> })._getMailGroupIdForMailAddress = async () => 'mail-group'
  const draft = { _id: ['test-mail-list', 'test-draft'], confidential: c.confidential, method: '0', attachments: [file._id],
    sender: { address: 'self@tuta.com', name: 'Self Sender' } }
  const recipients = [
    { address: 'friend@tuta.com', name: '', type: 'internal', contact: null },
    { address: 'outside@example.com', name: '', type: 'external', contact: { presharedPassword: 'correct horse battery staple' } },
  ]
  const sendAt = c.sendAt == null ? null : new Date(Number(c.sendAt))
  const returned = await facade.sendDraft(draft as never, recipients as never, 'en', sendAt, c.allowUndo)
  assert.deepEqual(returned.sendJob, ['send-job-list', 'send-job'])
  vectors.push({ seed, legacy: c.legacy, confidential: c.confidential, sendAtMillis: c.sendAt, allowUndo: c.allowUndo,
    userGroupKeyHex: hex(keyToUint8Array(userGroupKey.object)), userGroupKeyVersion: userGroupKey.version,
    mailGroupKeyHex: hex(keyToUint8Array(mailGroupKey.object)), mailGroupKeyVersion: mailGroupKey.version,
    sessionKeyHex: hex(keyToUint8Array(sessionKey)), fileKeyHex: hex(keyToUint8Array(fileKey)),
    senderName: draft.sender.name, password: recipients[1].contact!.presharedPassword,
    randomCalls: random.calls, posts })
}
export const output = { upstreamCommit: '332e57461cdc4fe4a4ad9bdc8555f56df02931c0', vectors }
