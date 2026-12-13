//+------------------------------------------------------------------+
//|                                                    AutoEntry.mq5 |
//|   Eksekutor entry per chart sesuai sinyal pribadi + AutoSLTP     |
//+------------------------------------------------------------------+
#property strict

#include <Trade\Trade.mqh>

//--- 1. MASTER AUTOENTRY (DEFAULT OFF)
input bool   InpEnableAutoEntry = false;                 // Master ON/OFF AutoEntry (default OFF)

//--- 2. KEYAKINAN (ON / OFF)
input bool   InpKey_65          = false;                 // Keyakinan 65% (Waspada)
input bool   InpKey_70          = true;                  // Keyakinan 70% (Sedang)
input bool   InpKey_78          = true;                  // Keyakinan 78% (Tinggi)
input bool   InpKey_90          = true;                  // Keyakinan 90% (Sangat Tinggi)

//--- 3. ARAH ENTRY (ON / OFF)
input bool   InpAllowBuy        = true;                  // Izinkan eksekusi BUY
input bool   InpAllowSell       = true;                  // Izinkan eksekusi SELL

//--- 4. KONDISI EMA (ON / OFF)
input bool   InpEMA_Retest12    = false;                 // Retest EMA 1/2 (paling rawan whipsaw)
input bool   InpEMA_Retest1     = true;                  // Retest / Transisi EMA 1
input bool   InpEMA_Retest2     = true;                  // Retest EMA 2
input bool   InpEMA_Retest3     = true;                  // Retest EMA 3

//--- 5. SESI WIB (ON / OFF)
input bool   InpUseSesi         = true;                  // Aktifkan filter sesi WIB
input bool   InpAsiaAwal        = false;                 // Asia Awal (00:00 - 06:59 WIB)
input bool   InpAsia            = true;                  // Asia (07:00 - 13:59 WIB)
input bool   InpLondon          = true;                  // London (14:00 - 19:59 WIB)
input bool   InpUSOpen          = true;                  // US Open (20:00 - 22:59 WIB)
input bool   InpUSLate          = false;                 // US Late (23:00 - 23:59 WIB)

//--- 6. LOT, AUTOSLTP & SUMBER SINYAL
input double InpLot             = 0.01;                  // Ukuran lot default
input ulong  InpMagicNumber     = 998877;                // Magic Number (samakan dgn AutoSLTP)
input string InpSignalFile      = "sinyal_pribadi.txt";  // File sinyal di MQL5\Files
input int    InpSignalExpMin    = 15;                    // Masa berlaku sinyal SL/TP (menit)
input int    InpDeviationPts    = 30;                    // Slippage order (points)

CTrade trade;
datetime g_lastProcessedSigTime = 0;
string   g_lastProcessedSigHash = "";

//--- State kontrol aktif per chart (disinkronkan dari Input & WebView)
bool     g_enableAutoEntry = false;
double   g_lot             = 0.01;
bool     g_allowBuy        = true;
bool     g_allowSell       = true;
bool     g_key65           = false;
bool     g_key70           = true;
bool     g_key78           = true;
bool     g_key90           = true;
bool     g_ema12           = false;
bool     g_ema1            = true;
bool     g_ema2            = true;
bool     g_ema3            = true;
bool     g_useSesi         = true;
bool     g_asiaAwal        = false;
bool     g_asia            = true;
bool     g_london          = true;
bool     g_usOpen          = true;
bool     g_usLate          = false;

bool     g_stateInitialized = false;
long     g_lastCmdTs        = 0;
datetime g_lastStatusPush   = 0;

void SyncStateFromInputs()
{
   g_enableAutoEntry = InpEnableAutoEntry;
   g_lot             = InpLot;
   g_allowBuy        = InpAllowBuy;
   g_allowSell       = InpAllowSell;
   g_key65           = InpKey_65;
   g_key70           = InpKey_70;
   g_key78           = InpKey_78;
   g_key90           = InpKey_90;
   g_ema12           = InpEMA_Retest12;
   g_ema1            = InpEMA_Retest1;
   g_ema2            = InpEMA_Retest2;
   g_ema3            = InpEMA_Retest3;
   g_useSesi         = InpUseSesi;
   g_asiaAwal        = InpAsiaAwal;
   g_asia            = InpAsia;
   g_london          = InpLondon;
   g_usOpen          = InpUSOpen;
   g_usLate          = InpUSLate;
}

string BoolStr(bool v) { return (v ? "true" : "false"); }

void WriteStatusJson()
{
   string fname = "autoentry_status_" + _Symbol + ".json";
   int handle = FileOpen(fname, FILE_WRITE | FILE_TXT | FILE_ANSI);
   if(handle == INVALID_HANDLE) return;

   double bal = AccountInfoDouble(ACCOUNT_BALANCE);
   double eq  = AccountInfoDouble(ACCOUNT_EQUITY);
   double fm  = AccountInfoDouble(ACCOUNT_MARGIN_FREE);
   string ccy = AccountInfoString(ACCOUNT_CURRENCY);

   string json = "{";
   json += "\"pair\":\"" + _Symbol + "\",";
   json += "\"currency\":\"" + ccy + "\",";
   json += "\"balance\":" + DoubleToString(bal, 2) + ",";
   json += "\"equity\":" + DoubleToString(eq, 2) + ",";
   json += "\"freeMargin\":" + DoubleToString(fm, 2) + ",";
   json += "\"enableAutoEntry\":" + BoolStr(g_enableAutoEntry) + ",";
   json += "\"lot\":" + DoubleToString(g_lot, 2) + ",";
   json += "\"allowBuy\":" + BoolStr(g_allowBuy) + ",";
   json += "\"allowSell\":" + BoolStr(g_allowSell) + ",";
   json += "\"key65\":" + BoolStr(g_key65) + ",";
   json += "\"key70\":" + BoolStr(g_key70) + ",";
   json += "\"key78\":" + BoolStr(g_key78) + ",";
   json += "\"key90\":" + BoolStr(g_key90) + ",";
   json += "\"ema12\":" + BoolStr(g_ema12) + ",";
   json += "\"ema1\":" + BoolStr(g_ema1) + ",";
   json += "\"ema2\":" + BoolStr(g_ema2) + ",";
   json += "\"ema3\":" + BoolStr(g_ema3) + ",";
   json += "\"useSesi\":" + BoolStr(g_useSesi) + ",";
   json += "\"asiaAwal\":" + BoolStr(g_asiaAwal) + ",";
   json += "\"asia\":" + BoolStr(g_asia) + ",";
   json += "\"london\":" + BoolStr(g_london) + ",";
   json += "\"usOpen\":" + BoolStr(g_usOpen) + ",";
   json += "\"usLate\":" + BoolStr(g_usLate);
   json += "}";

   FileWriteString(handle, json);
   FileClose(handle);
}

string ExtractJsonString(const string src, const string key)
{
   string pat = "\"" + key + "\"";
   int p = StringFind(src, pat);
   if(p < 0) return "";
   int colon = StringFind(src, ":", p + StringLen(pat));
   if(colon < 0) return "";
   int q1 = StringFind(src, "\"", colon + 1);
   if(q1 < 0) return "";
   int q2 = StringFind(src, "\"", q1 + 1);
   if(q2 < 0) return "";
   return StringSubstr(src, q1 + 1, q2 - q1 - 1);
}

long ExtractJsonLong(const string src, const string key)
{
   string pat = "\"" + key + "\"";
   int p = StringFind(src, pat);
   if(p < 0) return 0;
   int colon = StringFind(src, ":", p + StringLen(pat));
   if(colon < 0) return 0;
   string sub = StringSubstr(src, colon + 1, 24);
   StringTrimLeft(sub);
   return StringToInteger(sub);
}

double ExtractJsonDouble(const string src, const string key)
{
   string pat = "\"" + key + "\"";
   int p = StringFind(src, pat);
   if(p < 0) return 0.0;
   int colon = StringFind(src, ":", p + StringLen(pat));
   if(colon < 0) return 0.0;
   string sub = StringSubstr(src, colon + 1, 24);
   StringTrimLeft(sub);
   return StringToDouble(sub);
}

bool ExtractJsonBool(const string src, const string key, bool fallbackVal)
{
   string pat = "\"" + key + "\"";
   int p = StringFind(src, pat);
   if(p < 0) return fallbackVal;
   int colon = StringFind(src, ":", p + StringLen(pat));
   if(colon < 0) return fallbackVal;
   string sub = StringSubstr(src, colon + 1, 12);
   StringToLower(sub);
   if(StringFind(sub, "true") >= 0)  return true;
   if(StringFind(sub, "false") >= 0) return false;
   return fallbackVal;
}

void PollRemoteCommand()
{
   if(!FileIsExist("autoentry_cmd.json")) return;
   int handle = FileOpen("autoentry_cmd.json", FILE_READ | FILE_TXT | FILE_ANSI);
   if(handle == INVALID_HANDLE) return;

   string raw = "";
   while(!FileIsEnding(handle))
      raw += FileReadString(handle);
   FileClose(handle);

   long ts = ExtractJsonLong(raw, "ts");
   if(ts <= 0 || ts <= g_lastCmdTs) return;

   string targetPair = ExtractJsonString(raw, "pair");
   StringToUpper(targetPair);
   string chartSym = _Symbol;
   StringToUpper(chartSym);

   // Catat ts agar perintah pair lain tidak diproses berulang
   g_lastCmdTs = ts;
   if(targetPair != chartSym) return;

   g_enableAutoEntry = ExtractJsonBool(raw, "enableAutoEntry", g_enableAutoEntry);

   double newLot = ExtractJsonDouble(raw, "lot");
   if(newLot > 0.0) g_lot = NormalizeDouble(newLot, 2);

   g_allowBuy  = ExtractJsonBool(raw, "allowBuy",  g_allowBuy);
   g_allowSell = ExtractJsonBool(raw, "allowSell", g_allowSell);
   g_key65     = ExtractJsonBool(raw, "key65",     g_key65);
   g_key70     = ExtractJsonBool(raw, "key70",     g_key70);
   g_key78     = ExtractJsonBool(raw, "key78",     g_key78);
   g_key90     = ExtractJsonBool(raw, "key90",     g_key90);
   g_ema12     = ExtractJsonBool(raw, "ema12",     g_ema12);
   g_ema1      = ExtractJsonBool(raw, "ema1",      g_ema1);
   g_ema2      = ExtractJsonBool(raw, "ema2",      g_ema2);
   g_ema3      = ExtractJsonBool(raw, "ema3",      g_ema3);
   g_useSesi   = ExtractJsonBool(raw, "useSesi",   g_useSesi);
   g_asiaAwal  = ExtractJsonBool(raw, "asiaAwal",  g_asiaAwal);
   g_asia      = ExtractJsonBool(raw, "asia",      g_asia);
   g_london    = ExtractJsonBool(raw, "london",    g_london);
   g_usOpen    = ExtractJsonBool(raw, "usOpen",    g_usOpen);
   g_usLate    = ExtractJsonBool(raw, "usLate",    g_usLate);

   WriteStatusJson();
   g_lastStatusPush = TimeCurrent();
   Print("WebView sync sukses untuk ", _Symbol, " | Master=", (g_enableAutoEntry ? "ON" : "OFF"), " | Lot=", DoubleToString(g_lot, 2));
}

//--- Helper: ambil jam WIB saat ini (UTC+7)
int GetCurrentWIBHour()
{
   datetime utcNow = TimeGMT();
   datetime wibNow = utcNow + 7 * 3600;
   MqlDateTime dt;
   TimeToStruct(wibNow, dt);
   return dt.hour;
}

//--- Helper: cek apakah jam WIB sekarang diizinkan
bool IsWIBSessionAllowed()
{
   if(!g_useSesi) return true;

   int h = GetCurrentWIBHour();
   if(h >= 0 && h <= 6)   return g_asiaAwal;
   if(h >= 7 && h <= 13)  return g_asia;
   if(h >= 14 && h <= 19) return g_london;
   if(h >= 20 && h <= 22) return g_usOpen;
   if(h == 23)            return g_usLate;

   return false;
}

//--- Helper: cek apakah angka keyakinan diizinkan
bool IsConfidenceAllowed(int confPct)
{
   if(confPct == 65) return g_key65;
   if(confPct == 70) return g_key70;
   if(confPct == 78) return g_key78;
   if(confPct == 90) return g_key90;

   if(confPct < 68)  return g_key65;
   if(confPct < 74)  return g_key70;
   if(confPct < 84)  return g_key78;
   return g_key90;
}

//--- Helper: cek kondisi EMA berdasarkan teks strategi
bool IsEMAConditionAllowed(const string strategyText)
{
   string s = strategyText;
   StringToUpper(s);

   bool has12 = (StringFind(s, "1/2") >= 0 || StringFind(s, "EMA 1/2") >= 0);
   bool has3  = (StringFind(s, "EMA 3") >= 0);
   bool has2  = (StringFind(s, "EMA 2") >= 0);
   bool has1  = (StringFind(s, "EMA 1") >= 0);

   if(has3)
   {
      if(!g_ema3) return false;
      if(has12 && !g_ema12) return false;
      return true;
   }

   if(has12) return g_ema12;
   if(has2)  return g_ema2;
   if(has1)  return g_ema1;

   return true;
}

//--- Helper: ambil angka setelah label tertentu sampai spasi/kurung/akhir baris
string ExtractTokenAfter(const string text, const string label)
{
   int pos = StringFind(text, label);
   if(pos < 0) return "";

   int start = pos + StringLen(label);
   string sub = StringSubstr(text, start);
   StringTrimLeft(sub);
   StringTrimRight(sub);

   int spacePos = StringFind(sub, " ");
   int parenPos = StringFind(sub, "(");
   int nlPos    = StringFind(sub, "\n");

   int candidates[3];
   candidates[0] = (spacePos >= 0) ? spacePos : 999999;
   candidates[1] = (parenPos >= 0) ? parenPos : 999999;
   candidates[2] = (nlPos >= 0)    ? nlPos    : 999999;

   int endPos = MathMin(candidates[0], MathMin(candidates[1], candidates[2]));
   if(endPos < 999999 && endPos > 0)
      sub = StringSubstr(sub, 0, endPos);

   StringTrimLeft(sub);
   StringTrimRight(sub);
   return sub;
}

//--- Helper: ambil satu baris penuh setelah label
string ExtractLineAfter(const string text, const string label)
{
   int pos = StringFind(text, label);
   if(pos < 0) return "";

   string sub = StringSubstr(text, pos + StringLen(label));
   int nlPos = StringFind(sub, "\n");
   if(nlPos >= 0)
      sub = StringSubstr(sub, 0, nlPos);

   StringTrimLeft(sub);
   StringTrimRight(sub);
   return sub;
}

//--- Helper: normalisasi volume lot sesuai aturan simbol
double NormalizeLot(double rawLot)
{
   double step = SymbolInfoDouble(_Symbol, SYMBOL_VOLUME_STEP);
   double minV = SymbolInfoDouble(_Symbol, SYMBOL_VOLUME_MIN);
   double maxV = SymbolInfoDouble(_Symbol, SYMBOL_VOLUME_MAX);

   if(step <= 0.0) step = 0.01;
   double steps = MathFloor(rawLot / step + 1e-9);
   double lot   = steps * step;

   if(lot < minV) lot = minV;
   if(lot > maxV) lot = maxV;

   int lotDigits = 2;
   if(step == 1.0) lotDigits = 0;
   else if(step == 0.1) lotDigits = 1;
   else if(step == 0.01) lotDigits = 2;
   else if(step == 0.001) lotDigits = 3;

   return NormalizeDouble(lot, lotDigits);
}

//--- Helper: kirim GlobalVariable untuk AutoSLTPFromSignal.mq5
void PushSignalToAutoSLTP(int dir, double slPrice, double tpPrice)
{
   string prefix = "SIG_" + _Symbol + "_";
   double expTime = (double)(TimeCurrent() + InpSignalExpMin * 60);

   GlobalVariableSet(prefix + "DIR", (double)dir);
   GlobalVariableSet(prefix + "SL",  slPrice);
   GlobalVariableSet(prefix + "TP",  tpPrice);
   GlobalVariableSet(prefix + "EXP", expTime);
}

//--- Baca dan proses isi file sinyal terbaru
void CheckSignalFile()
{
   if(!FileIsExist(InpSignalFile)) return;

   int handle = FileOpen(InpSignalFile, FILE_READ | FILE_TXT | FILE_ANSI);
   if(handle == INVALID_HANDLE)
      handle = FileOpen(InpSignalFile, FILE_READ | FILE_TXT | FILE_UNICODE);

   if(handle == INVALID_HANDLE) return;

   string content = "";
   while(!FileIsEnding(handle))
   {
      string line = FileReadString(handle);
      content += line + "\n";
   }
   FileClose(handle);

   StringTrimLeft(content);
   StringTrimRight(content);
   if(StringLen(content) == 0) return;

   if(StringFind(content, "SIGNAL ENTRY") < 0 && StringFind(content, "ENTRY ") < 0)
      return;

   string sigHash = IntegerToString((int)StringLen(content)) + "_" +
                    ExtractLineAfter(content, "Pair:") + "_" +
                    ExtractLineAfter(content, "Action:") + "_" +
                    ExtractLineAfter(content, "Keyakinan:");

   if(sigHash == g_lastProcessedSigHash)
      return;

   string pairRaw = ExtractTokenAfter(content, "Pair:");
   StringToUpper(pairRaw);
   string chartSym = _Symbol;
   StringToUpper(chartSym);

   if(pairRaw == "" || pairRaw != chartSym)
      return;

   g_lastProcessedSigHash = sigHash;
   g_lastProcessedSigTime = TimeCurrent();

   if(!g_enableAutoEntry)
   {
      Print("AutoEntry OFF untuk ", _Symbol, " -> sinyal dilewati.");
      return;
   }

   if(!IsWIBSessionAllowed())
   {
      Print("Sesi WIB tidak aktif untuk ", _Symbol, " -> sinyal dilewati.");
      return;
   }

   string actionLine = ExtractLineAfter(content, "Action:");
   string actionUpper = actionLine;
   StringToUpper(actionUpper);

   int dir = 0;
   if(StringFind(actionUpper, "BUY") >= 0)       dir = 1;
   else if(StringFind(actionUpper, "SELL") >= 0) dir = -1;

   if(dir == 1 && !g_allowBuy)
   {
      Print("Allow BUY = false untuk ", _Symbol, " -> sinyal BUY dilewati.");
      return;
   }
   if(dir == -1 && !g_allowSell)
   {
      Print("Allow SELL = false untuk ", _Symbol, " -> sinyal SELL dilewati.");
      return;
   }
   if(dir != 1 && dir != -1)
   {
      Print("Arah BUY/SELL tidak terbaca pada Action: ", actionLine);
      return;
   }

   string confStr = ExtractTokenAfter(content, "Keyakinan:");
   StringReplace(confStr, "%", "");
   int confPct = (int)StringToInteger(confStr);

   if(!IsConfidenceAllowed(confPct))
   {
      Print("Keyakinan ", confPct, "% tidak aktif untuk ", _Symbol, " -> sinyal dilewati.");
      return;
   }

   string strategyLine = ExtractLineAfter(content, "Strategi:");
   if(!IsEMAConditionAllowed(strategyLine))
   {
      Print("Kondisi EMA tidak aktif (", strategyLine, ") untuk ", _Symbol, " -> sinyal dilewati.");
      return;
   }

   string slToken = ExtractTokenAfter(content, "SL:");
   string tpToken = ExtractTokenAfter(content, "TP:");
   double slPrice = StringToDouble(slToken);
   double tpPrice = StringToDouble(tpToken);

   PushSignalToAutoSLTP(dir, slPrice, tpPrice);

   double lot = NormalizeLot(g_lot);
   string comment = "AutoEntry_" + _Symbol;

   bool ok = false;
   if(dir == 1)
      ok = trade.Buy(lot, _Symbol, 0.0, 0.0, 0.0, comment);
   else
      ok = trade.Sell(lot, _Symbol, 0.0, 0.0, 0.0, comment);

   if(ok)
      Print("AutoEntry SUKSES ", (dir == 1 ? "BUY " : "SELL "), lot, " lot pada ", _Symbol, " | Keyakinan: ", confPct, "%");
   else
      Print("AutoEntry GAGAL pada ", _Symbol, " | RetCode: ", trade.ResultRetcode(), " - ", trade.ResultRetcodeDescription());
}

int OnInit()
{
   trade.SetExpertMagicNumber(InpMagicNumber);
   trade.SetDeviationInPoints(InpDeviationPts);

   if(!g_stateInitialized)
   {
      SyncStateFromInputs();
      g_stateInitialized = true;
   }

   WriteStatusJson();
   g_lastStatusPush = TimeCurrent();
   EventSetTimer(1);
   return INIT_SUCCEEDED;
}

void OnDeinit(const int reason)
{
   EventKillTimer();
}

void OnTimer()
{
   PollRemoteCommand();
   CheckSignalFile();

   if(TimeCurrent() - g_lastStatusPush >= 3)
   {
      WriteStatusJson();
      g_lastStatusPush = TimeCurrent();
   }
}

void OnTick()
{
   CheckSignalFile();
}