// NAGA registration creates an email/password account BEFORE linking a phone.
// Phone-only Auth accounts are not supported as registered NAGA accounts.
const MIN_IDLE_MS = 10 * 60 * 1000;

function isCleanupCandidate(user, now) {
  const providers = user.providerData || [];
  const created = Date.parse(user.metadata?.creationTime || "");
  const lastSignIn = Date.parse(user.metadata?.lastSignInTime || "");
  const refresh = user.metadata?.lastRefreshTime;
  const lastRefresh = refresh ? Date.parse(refresh) : lastSignIn;
  return Boolean(user.phoneNumber && !user.email && !user.disabled && !user.tenantId
    && !Object.keys(user.customClaims || {}).length
    && !user.multiFactor?.enrolledFactors?.length
    && providers.length === 1 && providers[0].providerId === "phone"
    && [created, lastSignIn, lastRefresh].every(t => Number.isFinite(t) && now - t >= MIN_IDLE_MS));
}

async function cleanupRecoveryAccounts(auth, db, now = Date.now()) {
  let pageToken;
  let deleted = 0;
  let failed = 0;
  do {
    const page = await auth.listUsers(1000, pageToken);
    for (const candidate of page.users) {
      if (!isCleanupCandidate(candidate, now)) continue;
      try {
        const refs = [db.doc(`users/${candidate.uid}`), db.doc(`users/${candidate.uid}/private/info`)];
        const docs = await db.getAll(...refs);
        if (docs.some(doc => doc.exists)) continue;
        // Recheck Auth and both documents immediately before deletion. There is
        // no atomic cross-service compare-and-delete API; keep email-first signup.
        const fresh = await auth.getUser(candidate.uid);
        if (!isCleanupCandidate(fresh, now) || fresh.phoneNumber !== candidate.phoneNumber) continue;
        if ((await db.getAll(...refs)).some(doc => doc.exists)) continue;
        await auth.deleteUser(candidate.uid);
        deleted++;
      } catch (error) {
        if (error.code !== "auth/user-not-found") failed++;
      }
    }
    pageToken = page.pageToken;
  } while (pageToken);
  return { deleted, failed };
}
module.exports = { isCleanupCandidate, cleanupRecoveryAccounts };
