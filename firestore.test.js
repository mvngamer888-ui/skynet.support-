const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ADMIN_UID = "admin_riyan_001";
const ADMIN_EMAIL = "mdriyanrahman420@gmail.com";
const TECH1_UID = "tech_sohel_002";
const TECH1_EMAIL = "sohel.tech@gmail.com";
const OUTSIDER_UID = "outsider_999";
const OUTSIDER_EMAIL = "outsider@gmail.com";
const WORKSPACE_ID = "ws_skynet_main";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function adminContext() {
  return testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  });
}

function tech1Context() {
  return testEnv.authenticatedContext(TECH1_UID, {
    email: TECH1_EMAIL,
    email_verified: true,
  });
}

function unverifiedAdminSpoofContext() {
  return testEnv.authenticatedContext(OUTSIDER_UID, {
    email: ADMIN_EMAIL,
    email_verified: false,
  });
}

function outsiderContext() {
  return testEnv.authenticatedContext(OUTSIDER_UID, {
    email: OUTSIDER_EMAIL,
    email_verified: true,
  });
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated and unverified-email spoof attacks are rejected", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const spoofDb = unverifiedAdminSpoofContext().firestore();
  const past = new Date(Date.now() - 1000);

  await assertFails(unauthDb.collection("workspaces").doc(WORKSPACE_ID).get());
  await assertFails(
    spoofDb.collection("workspaces").doc(WORKSPACE_ID).set({
      ownerUid: OUTSIDER_UID,
      ownerEmail: ADMIN_EMAIL,
      memberEmails: [ADMIN_EMAIL],
      businessName: "Skynet Broadband Network",
      whatsappNumber: "01711111111",
      paymentNumber: "01711111111",
      facebookPageUrl: "",
      welcomeMessage: "Hello",
      autoReplyEnabled: true,
      replyWhatsAppBusiness: true,
      replyWhatsAppPersonal: false,
      cooldownSeconds: 30,
      installationFee: 2000,
      createdAt: past,
      updatedAt: past,
    })
  );
});

test("Admin can create workspace, add 10+ team members, and assign tickets", async () => {
  const adminDb = adminContext().firestore();
  const techDb = tech1Context().firestore();
  const outsiderDb = outsiderContext().firestore();
  const created = new Date(Date.now() - 5000);
  const memberEmails = [ADMIN_EMAIL, TECH1_EMAIL];

  // Admin creates workspace
  await assertSucceeds(
    adminDb.collection("workspaces").doc(WORKSPACE_ID).set({
      ownerUid: ADMIN_UID,
      ownerEmail: ADMIN_EMAIL,
      memberEmails,
      businessName: "Skynet Broadband Network",
      whatsappNumber: "01712345678",
      paymentNumber: "01712345678",
      facebookPageUrl: "https://facebook.com/skynet",
      installationFee: 2000,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Admin adds 11 team members
  for (let i = 1; i <= 11; i++) {
    await assertSucceeds(
      adminDb.collection("workspaces").doc(WORKSPACE_ID).collection("team_members").doc(`m_${i}`).set({
        workspaceId: WORKSPACE_ID,
        ownerUid: ADMIN_UID,
        memberEmails,
        name: `Technician ${i}`,
        phone: `017000000${i < 10 ? "0" + i : i}`,
        email: i === 1 ? TECH1_EMAIL : `tech${i}@gmail.com`,
        area: `Zone ${i}`,
        role: "TECHNICIAN",
        active: true,
        createdAt: created,
        updatedAt: created,
      })
    );
  }

  // Admin creates a ticket and assigns it to Tech 1
  const ticketRef = adminDb.collection("workspaces").doc(WORKSPACE_ID).collection("tickets").doc("tkt_1");
  await assertSucceeds(
    ticketRef.set({
      workspaceId: WORKSPACE_ID,
      ownerUid: ADMIN_UID,
      memberEmails,
      customerName: "Karim",
      customerPhone: "01811223344",
      area: "Mirpur 10",
      issueSummary: "Red light blinking",
      category: "ISSUE",
      status: "OPEN",
      source: "WHATSAPP_AUTO",
      assignedMemberId: "m_1",
      assignedMemberName: "Technician 1",
      assignedMemberEmail: TECH1_EMAIL,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Team member can query workspace and see everyone's tickets
  await assertSucceeds(
    techDb.collection("workspaces").where("memberEmails", "array-contains", TECH1_EMAIL).get()
  );
  await assertSucceeds(
    techDb.collection("workspaces").doc(WORKSPACE_ID).collection("tickets")
      .where("memberEmails", "array-contains", TECH1_EMAIL).get()
  );

  // Team member can update ticket status (OPEN -> IN_PROGRESS -> RESOLVED)
  const techTicketRef = techDb.collection("workspaces").doc(WORKSPACE_ID).collection("tickets").doc("tkt_1");
  await assertSucceeds(
    techTicketRef.update({
      status: "IN_PROGRESS",
      updatedAt: new Date(Date.now() - 2000),
    })
  );

  // Team member CANNOT reassign ticket or add team members (Admin-only!)
  await assertFails(
    techTicketRef.update({
      assignedMemberName: "Someone Else",
      updatedAt: new Date(Date.now() - 1500),
    })
  );
  await assertFails(
    techDb.collection("workspaces").doc(WORKSPACE_ID).collection("team_members").doc("m_rogue").set({
      workspaceId: WORKSPACE_ID,
      ownerUid: TECH1_UID,
      memberEmails,
      name: "Rogue",
      phone: "017",
      email: "rogue@gmail.com",
      area: "X",
      role: "ADMIN",
      active: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Admin marks RESOLVED -> terminal state locks further status changes
  await assertSucceeds(
    ticketRef.update({
      status: "RESOLVED",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    ticketRef.update({
      status: "OPEN",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Outsider is completely blocked on direct doc get, unfiltered list, and querying Admin's email
  await assertFails(
    outsiderDb.collection("workspaces").doc(WORKSPACE_ID).collection("tickets").doc("tkt_1").get()
  );
  await assertFails(
    outsiderDb.collection("workspaces").doc(WORKSPACE_ID).collection("tickets").get()
  );
  await assertFails(
    outsiderDb.collection("workspaces").doc(WORKSPACE_ID).collection("tickets")
      .where("memberEmails", "array-contains", ADMIN_EMAIL).get()
  );
});

test("Packages and customers: Admin & member access and billing reminder update", async () => {
  const adminDb = adminContext().firestore();
  const techDb = tech1Context().firestore();
  const created = new Date(Date.now() - 5000);
  const memberEmails = [ADMIN_EMAIL, TECH1_EMAIL];

  await assertSucceeds(
    adminDb.collection("workspaces").doc(WORKSPACE_ID).set({
      ownerUid: ADMIN_UID,
      ownerEmail: ADMIN_EMAIL,
      memberEmails,
      businessName: "Skynet Broadband Network",
      whatsappNumber: "01712345678",
      paymentNumber: "01712345678",
      facebookPageUrl: "",
      welcomeMessage: "Welcome",
      autoReplyEnabled: true,
      replyWhatsAppBusiness: true,
      replyWhatsAppPersonal: false,
      cooldownSeconds: 30,
      installationFee: 2000,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    adminDb.collection("workspaces").doc(WORKSPACE_ID).collection("packages").doc("pkg_20").set({
      workspaceId: WORKSPACE_ID,
      ownerUid: ADMIN_UID,
      memberEmails,
      name: "Standard 20 Mbps",
      speedMbps: 20,
      priceBdt: 500,
      description: "20 Mbps Fiber",
      active: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  const custRef = adminDb.collection("workspaces").doc(WORKSPACE_ID).collection("customers").doc("c_1");
  await assertSucceeds(
    custRef.set({
      workspaceId: WORKSPACE_ID,
      ownerUid: ADMIN_UID,
      memberEmails,
      name: "Karim",
      phone: "01911223344",
      area: "Sector 7",
      packageName: "30 Mbps",
      monthlyFeeBdt: 800,
      billingDay: 5,
      billStatus: "DUE",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    techDb.collection("workspaces").doc(WORKSPACE_ID).collection("customers").doc("c_1").update({
      lastRemindedAt: new Date(Date.now() - 1000),
      billStatus: "PAID",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});
