const { getStorage } = require("firebase-admin/storage");

function objectFor(id) {
  const project = process.env.GCLOUD_PROJECT || process.env.GOOGLE_CLOUD_PROJECT;
  const bucket = process.env.FUNCTIONS_EMULATOR === "true"
    ? `${project || "demo-naga"}.firebasestorage.app`
    : "naga-e328c.firebasestorage.app";
  return getStorage().bucket(bucket).file(`child_photos/${id}/representative`);
}

module.exports = { objectFor };
