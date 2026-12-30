// v2026.12.30
package art.kquinn.kuemoney

/**
 * The banks, cards and wallets of each area, and the apps they have on Google Play. An area is a line with its country,
 * its money and that money's sign, and its name; then a line for each bank: its name, then its app or apps. "card" is a
 * credit card with an app of its own, "wallet" one that pays from other cards. A bank with no app takes a statement
 * only.
 */
internal const val BANK_LIST =
    """
@GB|GBP|£|United Kingdom
AIB (GB)|
AIB (NI)|ftb.ibank.android
American Express|card com.americanexpress.android.acctsvcs.uk
Aqua|card com.fd.accessplusecs.aqua
Asda Money|card jaja.asda.co.uk
Atom Bank|com.atombank.release
Bank of Ireland|com.bankofireland.mobilebanking
Bank of Scotland|com.grppl.android.shell.BOS
Barclaycard|card com.barclays.bca
Barclays|com.barclays.android.barclaysmobilebanking
Capital One|card com.ie.capitalone.uk
Chase|com.chase.intl
Co-operative Bank|com.cooperativebank.bank
Coutts & Co|com.coutts.model.prod.tadpole com.rbs.mobile.android.coutts
Coventry Building Society|com.cbs.prod
Danske Bank|com.danskebank.mobilebank3.uk
First Direct|com.firstdirect.bankingonthego
Fluid|card com.newday.fluid
Halifax|com.grppl.android.shell.halifax
HSBC|uk.co.hsbc.hsbcukmobilebanking
Jaja|card jajav2.co.uk
John Lewis Credit Card|card com.newdaycards.jlcc
Kroo|com.bsocial
Lloyds|com.grppl.android.shell.CMBlloydsTSB73
M&S Bank|com.mns.mnsuk.android
MBNA|card uk.co.mbna.cardservices.android
Metro Bank|uk.co.metrobankonline.mobile.android.production
Mettle|uk.co.mettle.app
Monese|com.monese.monese.live
Monzo|co.uk.getmondo
Nationwide|co.uk.Nationwide.Mobile
NatWest|com.rbs.mobile.android.natwest
Pulse|card com.newday.pulse
Royal Bank of Scotland|com.rbs.mobile.android.rbs
Santander|uk.co.santander.santanderUK
Smile|com.cooperativebank.smile
Starling Bank|com.starlingbank.android
Tandem|uk.co.tandem.android.app
Tesco|com.tescobank.mobile
thinkmoney|uk.co.thinkmoney.banking.production
Tide|com.tideplatform.banking
Triodos Bank|com.triodos.bankinguk
TSB|uk.co.tsb.newmobilebank uk.co.tsb.businessmobilebank
Ulster Bank|com.rbs.mobile.android.ubn
Vanquis|card com.vanquis.app
Virgin Money|com.virginmoney.uk.mobile.android
Virgin Money Credit Card|card com.virginmoney.cards
Yorkshire Building Society|uk.co.ybs.savings.external
Zable|card com.levelcard
Zopa|com.zopa.zeos
@AU|AUD|$|Australia
American Express|card com.americanexpress.android.acctsvcs.au
ANZ|com.anz.android.gomoney com.anz.lotus
Bank Australia|com.fusion.banking
Bank of Melbourne|org.bom.bank
BankSA|org.banksa.bank
Bankwest|au.com.bankwest.mobile
Bendigo Bank|com.bendigobank.mobile
BOQ|au.com.boq.mobilebanking
CommBank|com.commbank.netbank
Great Southern Bank|au.com.cua.mb
HSBC|au.com.hsbc.hsbcaustralia
ING|au.com.ingdirect.android
Macquarie|au.com.macquarie.banking
ME Bank|au.com.mebank.banking au.com.mebank.mobilebanking
NAB|au.com.nab.mobile
St.George|org.stgeorge.bank
Suncorp Bank|au.com.suncorp.marketplace
Ubank|au.com.bank86400
Up|au.com.up.money
Westpac|org.westpac.bank
@AT|EUR|€|Austria
Bank Austria|com.bankaustria.android.olb
bank99|at.bank99.meine.meine
BAWAG|com.bawagpsk.bawagpsk
easybank|com.easybank.easybank
Erste Bank and Sparkasse|at.erstebank.george
Oberbank|at.oberbank.mbanking
Raiffeisen|at.rsg.pfp
Volksbank|at.volksbank.volksbankmobile
@BE|EUR|€|Belgium
Argenta|be.argenta.bankieren
Belfius|be.belfius.directmobile.android
Beobank|com.beobank_prod.bad
BNP Paribas Fortis|com.bnpp.easybanking
CBC|com.kbc.mobile.android.phone.cbc
Crelan|be.crelan.channels.mobile.android.store
Hello bank!|com.bnpp.hellobank
ING|com.ing.banking
KBC|com.kbc.mobile.android.phone.kbc
Keytrade Bank|be.keytradebank.phone
Triodos Bank|com.triodos.bankingbe
@CA|CAD|$|Canada
American Express|card com.americanexpress.android.acctsvcs.ca
ATB|com.atb.ATBMobile
BMO|com.bmo.mobile
CIBC|com.cibc.android.mobi
Desjardins|com.desjardins.mobile
EQ Bank|com.eqbank.eqbank
KOHO|ca.koho
National Bank|ca.bnc.android
Neo Financial|com.neofinancial.neo
PC Financial|ca.pcfinancial.bank
RBC|com.rbc.mobile.android
Rogers Bank|card com.rogers.banking
Scotiabank|com.scotiabank.banking
Simplii|com.pcfinancial.mobile
Tangerine|ca.tangerine.clients.banking.app
TD|com.td
Wealthsimple|com.wealthsimple.trade
@DK|DKK|kr|Denmark
Arbejdernes Landsbank|dk.bec.android.mb1.b00020.prod
Danske Bank|com.danskebank.mobilebank3.dk
Jyske Bank|dk.jyskebank.drb
Lunar|com.lunarway.app
MobilePay|dk.danskebank.mobilepay
Nordea|dk.nordea.mobilebank
@FI|EUR|€|Finland
Aktia|com.aktia.mobilebank
Danske Bank|com.danskebank.mobilebank3.fi
Nordea|fi.nordea.mobilebank
OP|fi.op.android.opmobiili
POP Pankki|fi.poppankki.mobilebank
S-Pankki|fi.spankki
Säästöpankki|fi.saastopankki
@FR|EUR|€|France
Banque Populaire|fr.banquepopulaire.cyberplus
BNP Paribas|net.bnpparibas.mescomptes
BoursoBank|com.boursorama.android.clients
Caisse d'Epargne|com.caisseepargne.android.mobilebanking
CIC|com.cic_prod.bad
Crédit Agricole|fr.creditagricole.androidapp
Crédit Mutuel|com.cm_prod.bad
Crédit Mutuel de Bretagne|com.arkea.android.application.cmb
Fortuneo|com.fortuneo.android
Hello bank!|fr.bnpp.digitalbanking
La Banque Postale|com.fullsix.android.labanquepostale.accountaccess
LCL|fr.lcl.android.customerarea
Monabanq|com.mona_prod.bad
Nickel|com.fpe.comptenickel
Société Générale|mobi.societegenerale.mobile.lappli
Sumeria|com.lydia
@DE|EUR|€|Germany
C24 Bank|de.c24.bankapp
comdirect|de.comdirect.app
Commerzbank|de.commerzbanking.mobil
Consorsbank|de.consorsbank
Deutsche Bank|com.db.pwcc.dbmobile
DKB|com.dkbcodefactory.banking
GLS Bank|de.gls.banking
Hanseatic Bank|card com.hanseaticbank.banking
ING|de.ingdiba.bankingapp
norisbank|com.db.mm.norisbank
Postbank|de.postbank.banking
PSD Bank|de.psd.banking.app
Santander|de.santander.presentation
Sparda-Bank|de.sparda.banking.app
Sparkasse|com.starfinanz.smob.android.sfinanzstatus
TARGOBANK|com.targo_prod.bad
Tomorrow|one.tomorrow.app
Trade Republic|de.traderepublic.app
Volksbank Raiffeisenbank|de.fiduciagad.banking.vr
@IN|INR|₹|India
Axis Bank|com.axis.mobile
Bank of Baroda|com.bankofbaroda.bobworlddmb
Canara Bank|com.canarabank.mobility
HDFC Bank|com.hdfcbank.android.now
ICICI Bank|com.csam.icici.bank.imobile
IDFC FIRST Bank|com.idfcfirstbank.optimus
IndusInd Bank|com.indusind.indie
Kotak Mahindra|com.msf.kbank.mobile
Paytm|net.one97.paytm
PhonePe|com.phonepe.app
Punjab National Bank|com.Version1
SBI|com.sbi.lotusintouch
Union Bank of India|com.infrasoft.uboi
@IE|EUR|€|Ireland
AIB|aib.ibank.android
An Post Money|com.anpost.eco.apm ie.anpost.mobileapp
Avant Money|card ie.avantmoney.mobileapp
Bank of Ireland|com.bankofireland.mobilebanking
EBS|com.app.ebsbank
PTSB|com.nearform.ptsb
@IT|EUR|€|Italy
Banca MPS|it.copergmps.rt.pf.android.sp.bmps
Banco BPM|com.lynxspa.bancopopolare
BBVA|com.bbva.italy
BNL|it.bnl.apps.banking
BPER|it.gruppobper.ams.android.bper
Crédit Agricole|it.caitalia.apphub
Fineco|com.fineco.it
HYPE|it.hype.app
ING|it.ing.banking
Intesa Sanpaolo|com.latuabancaperandroid
isybank|com.intesasanpaolo.isybank.mobile
Mediolanum|com.mediolanum.android.fullbanca
Poste Italiane|com.posteitaliane.spim
Satispay|com.satispay.customer
Sella|com.sella.BancaSella
UniCredit|com.unicredit
@NL|EUR|€|Netherlands
ABN AMRO|com.abnamro.nl.mobile.payments
ASN Bank|nl.devolksbank.asn.bankieren
ING|com.ing.mobile
Knab|bvm.bvmapp
Rabobank|nl.rabomobiel
RegioBank|nl.devolksbank.regio.bankieren
SNS|nl.devolksbank.sns.bankieren
Triodos Bank|com.triodos.bankingnl
@NZ|NZD|$|New Zealand
American Express|card com.americanexpress.android.acctsvcs.nz
ANZ|nz.co.anz.android.mobilebanking
ASB|nz.co.asb.asbmobile
BNZ|nz.co.bnz.droidbanking
Co-operative Bank|nz.co.cooperativebank
Kiwibank|nz.co.kiwibank.mobile
SBS Bank|nz.co.sbsbank.mobile
TSB|tsb.mobilebanking
Westpac|nz.co.westpac
@NO|NOK|kr|Norway
Bulder|no.bulder.bank
DNB|no.apps.dnbnor
Eika|no.eika.mobilbank
Nordea|no.nordea.mobilebank
SpareBank 1|no.sparebank1.mobilbank
Sparebanken Norge|no.spv.mobilbank
Vipps|no.dnb.vipps
@PL|PLN|zł|Poland
Alior Bank|pl.aliorbank.aib
Bank Millennium|wit.android.bcpBankingApp.millenniumPL
Bank Pekao|softax.pekao.powerpay
BNP Paribas|com.finanteq.finance.bgz
Erste|pl.bzwbk.bzwbk24
ING|pl.ing.mojeing
mBank|pl.mbank
Nest Bank|pl.nestbank.nestbank
PKO Bank Polski|pl.pkobp.iko
VeloBank|com.getingroup.mobilebanking
@PT|EUR|€|Portugal
ActivoBank|wit.android.bcpBankingApp.activoBank
Bankinter|com.bankinter.portugal.bmb
BPI|pt.bancobpi.mobile.fiabilizacao
Caixa Geral de Depósitos|cgd.pt.caixadirectaparticulares
Crédito Agrícola|ca.mobile.explorer
MB WAY|pt.sibs.android.mbway
Millennium bcp|wit.android.bcpBankingApp.millennium
moey!|pt.moey.app
Montepio|caixaeconomica.androidmobile
novobanco|pt.novobanco.nbsmarter
Santander|pt.santander.oneappparticulares
@SG|SGD|$|Singapore
Citibank|com.citibank.mobile.sg
DBS|com.dbs.sg.dbsmbanking com.dbs.dbspaylah
GXS|sg.com.gxs.app
HSBC|sg.com.hsbc.hsbcsingapore
Maybank|sg.maybank.mae
OCBC|com.ocbc.mobile
Standard Chartered|air.app.scb.breeze.android.main.sg.prod
Trust|sg.trust
UOB|com.uob.mighty.app
@ZA|ZAR|R|South Africa
Absa|com.barclays.absa.banking
African Bank|za.co.android.africanbank
Capitec|capitec.acuity.mobile.prod
Discovery Bank|bank.discovery.banking.production.release
FNB|za.co.fnb.connect.itt
Investec|com.investec.app
Nedbank|za.co.nedbank
Standard Bank|com.sbg.mobile.phone
TymeBank|za.co.gotyme
@ES|EUR|€|Spain
ABANCA|com.abanca.bancamovil.particulares
Banco Sabadell|net.inverline.bancosabadell.officelocator.android
Bankinter|com.bankinter.launcher
BBVA|com.bbva.bbvacontigo
CaixaBank|es.lacaixa.mobile.android.newwapicon
EVO Banco|es.evobanco.bancamovil
Ibercaja|es.ibercaja.ibercajaapp
imagin|com.imaginbank.app
ING|www.ingdirect.nativeframe
Kutxabank|com.kutxabank.android
Openbank|es.openbank.mobile
Ruralvía|com.rsi.nba
Santander|es.bancosantander.apps
Unicaja|es.unicajabanco.app
@SE|SEK|kr|Sweden
Danske Bank|com.danskebank.mobilebank3.se
Handelsbanken|com.handelsbanken.mobile.android
ICA Banken|se.icabanken
Länsförsäkringar|se.lf.mobile.android
Nordea|se.nordea.mobilebank
SBAB|se.sbab.bankapp
SEB|se.seb.privatkund
Swedbank|se.swedbank.mobil
Swish|se.bankgirot.swish
@CH|CHF|CHF|Switzerland
BCV|ch.bcv.mobile.android
Migros Bank|ch.migrosbank.android
neon|com.neonbanking.app
PostFinance|ch.postfinance.android
Raiffeisen|ch.raiffeisen.android
UBS|com.ubs.swidKXJ.android
Valiant|com.valiant.mobilebanking.release
Yuh|com.yuh
Zürcher Kantonalbank|ch.zkb.slv.mobile.client.android
@US|USD|$|United States
Ally|com.ally.MobileBanking
American Express|card com.americanexpress.android.acctsvcs.us
Bank of America|com.infonow.bofa
Barclays US|card com.barclaycardus
Capital One|com.konylabs.capitalone
Cash App|com.squareup.cash
Chase|com.chase.sig.android
Chime|com.onedebit.chime
Citi|com.citi.citimobile
Citizens Bank|com.citizensbank.androidapp
Discover|com.discoverfinancial.mobile
Fifth Third Bank|com.clairmail.fth
Huntington|com.huntington.m
KeyBank|com.key.android
M&T Bank|com.mtb.mbanking.sc.retail.prod
Navy Federal|com.navyfederal.android
PNC|com.pnc.ecommerce.mobile
Regions|com.regions.mobbanking
Schwab|com.schwab.mobile
SoFi|com.sofi.mobile
TD Bank|com.tdbank
Truist|com.truist.mobile
U.S. Bank|com.usbank.mobilebanking
USAA|com.usaa.mobile.android.usaa
Venmo|com.venmo
Wells Fargo|com.wf.wellsfargomobile
@*|||Everywhere
bunq|com.bunq.android
Curve|wallet com.imaginecurve.curve.prd
Google Wallet|wallet com.google.android.apps.walletnfcrel
Klarna|wallet com.myklarnamobile
N26|de.number26.android
PayPal|wallet com.paypal.android.p2pmobile
Revolut|com.revolut.revolut
Samsung Wallet|wallet com.samsung.android.spay
Wise|com.transferwise.android
"""
