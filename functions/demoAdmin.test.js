const {test} = require("node:test");
const assert = require("node:assert/strict");
const {hasActiveDemoAdminClaim} = require("./demoAdmin");

test("active administrator claims require a future expiry", () => {
  const now = Date.now();
  assert.equal(hasActiveDemoAdminClaim({
    demoAdmin: true,
    demoAdminExpiresAt: now + 1000,
  }, now), true);
  assert.equal(hasActiveDemoAdminClaim({demoAdmin: true}, now), false);
  assert.equal(hasActiveDemoAdminClaim({
    demoAdmin: true,
    demoAdminExpiresAt: now - 1,
  }, now), false);
  assert.equal(hasActiveDemoAdminClaim({
    demoAdmin: false,
    demoAdminExpiresAt: now + 1000,
  }, now), false);
});
