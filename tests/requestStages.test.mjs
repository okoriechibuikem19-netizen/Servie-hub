import assert from 'node:assert/strict'
import { test } from 'node:test'
import { requestStages, stageFor } from '../src/utils/requestStages.js'

// stageFor(booking) decides how many steps of the progress bar are green.
// It returns { index, stopped }: index is the position in requestStages
// (0 = 'Sent' … 3 = 'Done'); stopped is true when the request ended early.
//
// A booking only needs the fields stageFor reads, for example:
//   { status: 'pending' }
//   { status: 'connected', jobStatus: 'accepted', communicationAvailable: true }
//   { status: 'declined' }

test('the progress bar has four stages in order', () => {
  assert.deepEqual(requestStages, ['Sent', 'Replies', 'Connected', 'Done'])
})

test('stageFor maps each request state to the right meter segment', () => {
  // TODO(human): add one assertion per case you think matters, e.g.
  // assert.deepEqual(stageFor({ status: 'pending' }), { index: 0, stopped: false })
  void stageFor
})
