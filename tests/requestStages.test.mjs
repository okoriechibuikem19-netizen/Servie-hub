import assert from 'node:assert/strict'
import { test } from 'node:test'
import { requestStages, stageFor } from '../src/utils/requestStages.js'

// stageFor(booking) decides how many segments of the status meter are lit.
// It returns { index, stopped }: index is the position in requestStages
// (0 = 'Sent' … 4 = 'Done'); stopped is true when the request ended early.
//
// A booking only needs the fields stageFor reads, for example:
//   { status: 'pending' }
//   { status: 'connected', jobStatus: 'accepted', communicationAvailable: true }
//   { status: 'declined' }

test('the status meter has five stages in order', () => {
  assert.deepEqual(requestStages, ['Sent', 'Available', 'Connected', 'Job agreed', 'Done'])
})

test('stageFor maps each request state to the right meter segment', () => {
  // TODO(human): add one assertion per case you think matters, e.g.
  // assert.deepEqual(stageFor({ status: 'pending' }), { index: 0, stopped: false })
  void stageFor
})
