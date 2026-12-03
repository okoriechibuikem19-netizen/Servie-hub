import test from 'node:test'
import assert from 'node:assert/strict'
import { distanceKm, lagosAreas, nearestLagosArea } from '../src/data/locations.js'

test('a point at an area centre matches that area', () => {
  for (const place of lagosAreas) assert.equal(nearestLagosArea(place.lat, place.lng).area, place.area)
})

test('real places map to the expected area', () => {
  assert.equal(nearestLagosArea(6.5158, 3.3898).area, 'Akoka')          // University of Lagos
  assert.equal(nearestLagosArea(6.4316, 3.4206).area, 'Victoria Island') // Eko Hotel area
  assert.equal(nearestLagosArea(6.4698, 3.5852).area, 'Ajah')
  assert.equal(nearestLagosArea(6.6194, 3.5105).inLagos, true)
})

test('places outside Lagos are not forced onto a Lagos area', () => {
  const abuja = nearestLagosArea(9.0765, 7.3986)
  assert.equal(abuja.inLagos, false)
  assert.ok(abuja.distanceKm > 400)
  assert.equal(nearestLagosArea(7.3775, 3.9470).inLagos, false) // Ibadan
})

test('bad input gives no answer instead of a fake default', () => {
  assert.equal(nearestLagosArea(Number.NaN, 3.3), null)
  assert.equal(nearestLagosArea(undefined, undefined), null)
})

test('distance is symmetric and roughly right', () => {
  const yaba = { lat: 6.5095, lng: 3.3711 }
  const ikeja = { lat: 6.6018, lng: 3.3515 }
  assert.equal(distanceKm(yaba, ikeja), distanceKm(ikeja, yaba))
  assert.ok(distanceKm(yaba, ikeja) > 9 && distanceKm(yaba, ikeja) < 12)
})
