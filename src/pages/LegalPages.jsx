import { useEffect } from 'react'
import { Link } from 'react-router-dom'
import { FileWarning } from 'lucide-react'

// DRAFT TEMPLATES ONLY. Not legal advice and not in force.
// Written to describe what the app actually does, so a Nigerian lawyer can check
// them against the Nigeria Data Protection Act 2023 (NDPA), any regulations and
// directives of the Nigeria Data Protection Commission (NDPC), consumer protection
// law and other Nigerian law, and finalise them. Text in [square brackets] must be
// completed by the business. Do not remove the DRAFT banner until that is done.

function DraftBanner({ document }) {
  return <div className="draft-banner" role="note">
    <FileWarning size={20} aria-hidden="true" />
    <div><strong>DRAFT, not in force.</strong> This {document} is a template for review by a Nigerian lawyer against the Nigeria Data Protection Act 2023 and other applicable law. It is not legal advice and is not yet an agreement with you. Items in [square brackets] are still to be completed.</div>
  </div>
}

function useDraftTitle(title) {
  useEffect(() => {
    const previous = document.title
    document.title = `${title} (DRAFT) · Service Hub`
    const robots = document.createElement('meta')
    robots.name = 'robots'
    robots.content = 'noindex' // drafts should not appear in search engines
    document.head.appendChild(robots)
    return () => { document.title = previous; robots.remove() }
  }, [title])
}

const Note = ({ children }) => <p className="counsel-note"><strong>For counsel:</strong> {children}</p>

export function PrivacyPage() {
  useDraftTitle('Privacy Notice')
  return <main className="page-shell legal-page">
    <DraftBanner document="Privacy Notice" />
    <h1>Privacy Notice <span className="draft-tag">DRAFT</span></h1>
    <p className="muted">Version [0.1-draft] · Last updated [date] · Applies to the Service Hub website and app in Lagos, Nigeria.</p>

    <h2>1. Who we are</h2>
    <p>Service Hub is operated by [registered company name], RC [number], of [registered address], Nigeria (“we”, “us”). We are the data controller for the personal data described here. Contact for privacy questions: [privacy@yourdomain.ng]. Data Protection Officer: [name / contact, if required].</p>
    <Note>Confirm whether we must register with the NDPC as a data controller or processor of major importance, and whether a Data Protection Officer must be appointed, given expected user numbers and the data processed.</Note>

    <h2>2. What we collect and why</h2>
    <div className="legal-table-wrap"><table className="legal-table">
      <thead><tr><th scope="col">Data</th><th scope="col">When</th><th scope="col">Why we use it</th><th scope="col">Lawful basis [to confirm]</th></tr></thead>
      <tbody>
        <tr><td>Name, email address, password (stored only as a one-way hash), whether your email is confirmed</td><td>When you create an account</td><td>To run your account, log you in, confirm your email and send service emails</td><td>Contract</td></tr>
        <tr><td>Your phone number, email, name and the exact address of a job</td><td>When you send a request</td><td>Kept private. Shared only with the one artisan you pay the connection fee to, so you can arrange the job</td><td>Contract</td></tr>
        <tr><td>Job details: service, answers to the request questions, area (neighbourhood), preferred date and time, budget</td><td>When you send a request</td><td>Shown to the artisan you chose so they can reply; area only, never your exact address, before payment</td><td>Contract</td></tr>
        <tr><td>Messages in the chat</td><td>After you connect with an artisan</td><td>To let you and the artisan agree the job; reviewed by our staff only for a support case or safety</td><td>Contract; legitimate interests (support, safety)</td></tr>
        <tr><td>Payment details: amount, reference, status, the payment provider’s transaction ID</td><td>When you pay the connection fee</td><td>To confirm payment, connect you, and process refunds. Card or bank details are entered on Paystack’s pages; we never see or store them</td><td>Contract; legal obligation (records)</td></tr>
        <tr><td>Artisan profile: business name, bio, services and prices, areas covered, availability, work photos, phone number (private until a customer pays)</td><td>When an artisan creates a profile</td><td>To show the public profile and connect paying customers</td><td>Contract</td></tr>
        <tr><td>Artisan checks: whether ID, guarantor and references were checked, a short staff note</td><td>When our staff check an artisan</td><td>To show the “ID and guarantor checked” badge and keep customers safe</td><td>Legitimate interests [counsel: consider consent for ID checks]</td></tr>
        <tr><td>Reviews: star rating, comment, your first name and last initial</td><td>If you review a finished job</td><td>Shown publicly on the artisan’s profile</td><td>Consent / legitimate interests [to confirm]</td></tr>
        <tr><td>Support reviews and Contact us messages</td><td>When you contact us</td><td>To answer you and decide refunds</td><td>Contract; legitimate interests</td></tr>
        <tr><td>Technical data: session and security cookies, IP address</td><td>When you use the site</td><td>To keep you logged in, protect against attacks (CSRF) and limit abuse (rate limits)</td><td>Legitimate interests (security)</td></tr>
        <tr><td>Your location (only if you tap “Use my location” and allow it)</td><td>In your browser only</td><td>To suggest your nearest Lagos area. The coordinates stay in your browser; only the area name is used</td><td>Consent (browser permission)</td></tr>
      </tbody>
    </table></div>
    <p>Work photos have hidden data (such as the GPS location where they were taken) removed when uploaded. We do not sell personal data and do not use it for advertising.</p>
    <Note>Confirm the lawful basis for each row under the NDPA, and whether consent is needed anywhere it is not listed. Confirm the approach for ID and guarantor checks (we record only that checks were done, not copies of documents: [confirm the business process]).</Note>

    <h2>3. Who we share it with</h2>
    <ul>
      <li><strong>The artisan you pay to connect with</strong>: your name, phone, email and job address, only after payment.</li>
      <li><strong>Paystack</strong> (payment processing) [and its terms].</li>
      <li><strong>Our service providers</strong> who host and run the service for us: [hosting provider], [database provider], [email provider]. They may only use the data to provide their service to us.</li>
      <li><strong>Authorities</strong>, when the law requires it.</li>
    </ul>
    <Note>List each processor, where it stores data, and the contract terms in place. If any data is stored or processed outside Nigeria (for example cloud hosting), confirm the legal basis and safeguards for cross-border transfer under the NDPA.</Note>

    <h2>4. How long we keep it</h2>
    <ul>
      <li>Contact us messages: deleted automatically after 365 days.</li>
      <li>Records of payment provider notifications: deleted after 90 days.</li>
      <li>Login sessions: end after 7 days without use, or when you log out or reset your password.</li>
      <li>Accounts, requests, messages, payments, refunds, reviews and staff action records: kept while your account is open and for [period] afterwards, because they are needed for disputes, refunds and accounting.</li>
    </ul>
    <Note>Set the retention periods (including tax and accounting record requirements) and how account deletion requests are handled.</Note>

    <h2>5. How we protect it</h2>
    <p>Passwords are stored as one-way hashes. Contact details are kept separately from job details and released only to the paid artisan. The site uses HTTPS, secure cookies, protection against cross-site requests, rate limits, encrypted two-step login for staff, and a record of staff actions. No system is perfectly secure; if a breach affects your data, we will notify you and the regulator as the law requires.</p>
    <Note>Confirm breach notification duties and timelines to the NDPC and to affected people under the NDPA.</Note>

    <h2>6. Your rights</h2>
    <p>Subject to the law, you can ask to: see the personal data we hold about you; correct it; delete it; restrict or object to some uses; receive a copy in a portable format; and withdraw consent where we rely on consent. You can also complain to the Nigeria Data Protection Commission (NDPC). To use these rights, email [privacy@yourdomain.ng]; we will reply within [timeframe].</p>
    <Note>Confirm the list of rights, any exceptions, the response deadline, and the NDPC’s current complaint contact details.</Note>

    <h2>7. Children</h2>
    <p>Service Hub is for people aged 18 and over. [Confirm age limit and handling of minors’ data.]</p>

    <h2>8. Changes</h2>
    <p>We will post changes here with a new date, and tell you by email about important ones.</p>

    <p className="muted">See also the draft <Link to="/terms">Terms of Use</Link>.</p>
  </main>
}

export function TermsPage() {
  useDraftTitle('Terms of Use')
  return <main className="page-shell legal-page">
    <DraftBanner document="Terms of Use" />
    <h1>Terms of Use <span className="draft-tag">DRAFT</span></h1>
    <p className="muted">Version [0.1-draft] · Last updated [date]</p>

    <h2>1. About Service Hub</h2>
    <p>Service Hub, operated by [registered company name], RC [number], helps people in Lagos find independent artisans (electricians, plumbers, AC technicians, cleaners and painters) and get in touch with them. <strong>Artisans are independent businesses, not our employees or agents.</strong> The job itself, its price and its quality are agreed between you and the artisan.</p>
    <Note>Confirm the platform’s legal role and wording under Nigerian consumer protection law (including the Federal Competition and Consumer Protection Act).</Note>

    <h2>2. Accounts</h2>
    <p>You must be 18 or over, give accurate details, confirm your email, and keep your password secret. One account can both request jobs and offer services. We may suspend accounts that break these terms.</p>

    <h2>3. How requests and the connection fee work</h2>
    <ul>
      <li>Sending a request is free. Replying “available” or “not available” is free for artisans.</li>
      <li>If an artisan says they are available, you can choose to pay a <strong>connection fee of ₦[1,000]</strong> to Service Hub. It pays for the introduction: you both receive each other’s phone numbers and a private chat for that request. It is <strong>not</strong> the artisan’s price and is not part of the job payment.</li>
      <li>You pay the artisan directly for the job, as you agree with them. Service Hub does not hold or guarantee job payments.</li>
      <li>Payments are processed by Paystack. [While payments are in demo mode, no real money is taken.]</li>
    </ul>

    <h2>4. Refunds of the connection fee</h2>
    <p>If the artisan does not engage with you after you paid, you can ask for a review from the request page. Our team looks at the chat and the timing. If we approve a refund, it goes back through the payment provider to how you paid; it is shown as refunded only after the provider confirms it. Once a refund is made, the chat for that request closes. Contact details you already received cannot be taken back. A fee paid after you cancelled a request is refunded.</p>
    <Note>Set the engagement window, refund eligibility and timeframes, and confirm they meet consumer protection requirements.</Note>

    <h2>5. Artisans’ responsibilities</h2>
    <ul>
      <li>Give true information about yourself, your services, prices and areas, and keep it up to date.</li>
      <li>Do not put phone numbers, emails, links or social handles in your public profile, photos or reviews replies.</li>
      <li>Upload only photos of your own work that you have the right to use.</li>
      <li>Hold any licences, permits and insurance your trade requires, and work safely. [Counsel: confirm trade-specific requirements, e.g. electrical work.]</li>
      <li>Our ID, guarantor and reference checks are limited checks, not a guarantee of an artisan’s work or conduct.</li>
    </ul>

    <h2>6. Customers’ responsibilities</h2>
    <p>Describe jobs honestly, be available as agreed, pay the artisan what you agree, and treat artisans with respect. Reviews must be honest, about a real finished job, and free of abuse or personal details. We may hide reviews that break these rules.</p>

    <h2>7. Things you must not do</h2>
    <p>Harass anyone; post false, illegal or offensive content; try to get around the connection fee by sharing contact details in public parts of the site; scrape or overload the service; or try to access accounts or data that are not yours.</p>

    <h2>8. Our responsibility</h2>
    <p>[To be drafted by counsel: limits of liability, exclusions, what Service Hub is and is not responsible for (for example the artisan’s work, injuries or damage during a job), and any guarantees required by law.]</p>

    <h2>9. Changes, law and disputes</h2>
    <p>We may update these terms and will post the new version with a date, telling you by email about important changes. These terms are governed by the laws of the Federal Republic of Nigeria. [Counsel: courts/venue (e.g. Lagos State), dispute resolution and mediation.]</p>

    <h2>10. Contact</h2>
    <p>[registered company name], [address]. Email: [support@yourdomain.ng]. Or use <Link to="/contact">Contact us</Link>.</p>

    <p className="muted">See also the draft <Link to="/privacy">Privacy Notice</Link>.</p>
  </main>
}
