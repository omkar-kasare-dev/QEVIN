package com.example.qevin.presentation.settings.components


class PolicySection(val title: String, val paragraphs: List<String>)

/** Keep in sync with the web page. Lines starting with "• " are shown as bullets. */
object PrivacyPolicyText {

    const val LAST_UPDATED = "Last updated: 24 December 2026"

    // Replace before release.
    private const val OPERATOR = "[Your name or company]"

    val sections: List<PolicySection> = listOf(
        PolicySection(
            "Who we are",
            listOf(
                "QEVIN is a messaging app run by $OPERATOR (\"we\", \"us\"). This page explains " +
                        "what information QEVIN collects, why, and the choices you have. If you have a " +
                        "question, write to ${SupportLinks.SUPPORT_EMAIL}."
            )
        ),
        PolicySection(
            "Information you give us",
            listOf(
                "• Account details: your name, email address and mobile number, which you enter " +
                        "when you sign up. Your mobile number is checked with a one-time code. Your " +
                        "password is handled by Google's sign-in service and we never see it.",
                "• Profile: your username, About text and profile photo, if you add them. Other " +
                        "signed-in QEVIN users can see your name, username, photo and About so they " +
                        "can find you.",
                "• Messages: text you send in chats and groups."
            )
        ),
        PolicySection(
            "How your messages are protected",
            listOf(
                "Messages are end-to-end encrypted. Your phone locks each message before it is " +
                        "sent, and only the people in that chat can unlock it. We store only the " +
                        "locked version and cannot read it.",
                "To make this work, your phone creates a pair of keys. The public key is stored on " +
                        "our servers so others can send to you. The private key stays on your phone.",
                "Optional backup: if you turn on key backup, an encrypted copy of your keys is " +
                        "stored with us. Only your backup password can open it. We cannot recover it, " +
                        "and if you forget the password the backup can't be used.",
                "What we can still see: who sent a message, which chat it belongs to, when it was " +
                        "sent, who is in a chat, roughly how large a message is, and when people last " +
                        "opened a chat (used for read ticks and unread counts)."
            )
        ),
        PolicySection(
            "Contacts (optional)",
            listOf(
                "If you allow access to your contacts, QEVIN compares the phone numbers in them " +
                        "with registered users so it can show who is already on QEVIN. We do not save " +
                        "your contact list. You can turn this off at any time in your phone's settings."
            )
        ),
        PolicySection(
            "Online status and typing",
            listOf(
                "While you use the app, people you chat with may see that you are online or " +
                        "typing. This is temporary and is not kept as a history."
            )
        ),
        PolicySection(
            "Stored on your phone",
            listOf(
                "To work offline and keep things private, your phone stores messages waiting to be " +
                        "sent (encrypted), your recent searches, messages you removed for yourself, " +
                        "safety-number checks you confirmed, and your private encryption keys. " +
                        "Decrypted text is kept in memory only while the app is running. Screenshots " +
                        "and screen recording are blocked inside the app. You can clear your search " +
                        "history in Settings."
            )
        ),
        PolicySection(
            "How we use information",
            listOf(
                "To create your account, sign you in, deliver messages, help people find each " +
                        "other, and keep the service working and safe. We do not sell your " +
                        "information, show ads, or build advertising profiles. At the time of writing " +
                        "we do not use analytics or crash-reporting tools. If this changes, we will " +
                        "update this page."
            )
        ),
        PolicySection(
            "Who we share it with",
            listOf(
                "Google Firebase (Authentication, Cloud Firestore and Realtime Database) stores " +
                        "and processes data for us. Other people see what you send them and the " +
                        "profile details above. We may share information if the law requires it."
            )
        ),
        PolicySection(
            "Your choices",
            listOf(
                "• Edit your profile in the app.",
                "• Block people in a chat or in Settings.",
                "• Delete a message you sent, for everyone.",
                "• Turn off contacts access in your phone's settings.",
                "• Ask us to delete your account by emailing ${SupportLinks.SUPPORT_EMAIL} from " +
                        "the address on your account."
            )
        ),
        PolicySection(
            "Keeping and deleting information",
            listOf(
                "We keep your information while your account exists. When you ask us to delete " +
                        "your account, we delete your profile, public key and key backup within 30 " +
                        "days. Encrypted messages you already sent may remain for the people you sent " +
                        "them to, unless you delete them for everyone first."
            )
        ),
        PolicySection(
            "Children",
            listOf(
                "QEVIN is not meant for children under 13, or under the age required by the law " +
                        "where you live. If you think a child has signed up, contact us and we will " +
                        "remove the account."
            )
        ),
        PolicySection(
            "Changes to this policy",
            listOf(
                "We may update this policy. The date at the top shows the latest version. If we " +
                        "make important changes, we will tell you in the app."
            )
        )
    )
}