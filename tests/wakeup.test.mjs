// When the free backend is asleep, which answers may be retried?
// A change (POST etc.) must never be sent twice: only retried when the answer
// proves our server never received it.
import test from 'node:test'
import assert from 'node:assert/strict'
import { shouldRetryWhileWaking as retry } from '../src/services/http.js'

test('reads are retried while the hosting says the server is starting', () => {
  assert.equal(retry({ method: 'GET', status: 503, json: false }), true)
  assert.equal(retry({ method: 'GET', status: 502, json: false }), true)
  assert.equal(retry({ method: 'GET', status: 504, json: false }), true)
  assert.equal(retry({ method: 'GET', status: 200, json: false }), true) // a loading page, not our JSON
  assert.equal(retry({ method: 'GET', networkError: new Error('x') }), true)
})

test('answers from our own API are never retried', () => {
  assert.equal(retry({ method: 'GET', status: 503, json: true }), false)
  assert.equal(retry({ method: 'GET', status: 500, json: true }), false)
  assert.equal(retry({ method: 'GET', status: 200, json: true }), false)
  assert.equal(retry({ method: 'POST', status: 204, json: false }), false)
})

test('changes are retried only when they certainly did not arrive', () => {
  assert.equal(retry({ method: 'POST', status: 503, json: false }), true)
  assert.equal(retry({ method: 'POST', status: 502, json: false }), false) // might have been processed
  assert.equal(retry({ method: 'POST', status: 504, json: false }), false)
  assert.equal(retry({ method: 'POST', networkError: new Error('x') }), false)
})

test('offline is not "waking up"', () => {
  assert.equal(retry({ method: 'GET', networkError: new Error('x'), online: false }), false)
})
