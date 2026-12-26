package com.sami.keyboard;

import java.util.*;

// Basic English word list + typo corrections for Auto-Correction / Predictive.
public class Words {
    public static final String[] COMMON = ("the of and a to in is you that it he was for on are as with his they i "
        + "at be this have from or one had by word but not what all were we when your can said there use an each which "
        + "she do how their if will up other about out many then them these so some her would make like him into time "
        + "has look two more write go see number no way could people my than first water been call who oil its now find "
        + "long down day did get come made may part over new sound take only little work know place year live me back "
        + "give most very after thing our just name good sentence man think say great where help through much before "
        + "line right too mean old any same tell boy follow came want show also around form three small set put end "
        + "does another large must big even such because turn here why ask went men read need land different home us "
        + "move try kind hand picture again change off play spell air away animal house point page letter mother answer "
        + "found study still learn should world high every near add food between own below country plant last school "
        + "father keep tree never start city earth eye light thought head under story saw left few while along might "
        + "close something seem next hard open example begin life always those both paper together got group often run "
        + "thanks thank please hello yes okay today tomorrow yesterday morning night love happy good morning friend "
        + "family brother sister mother father phone message call video photo money work home school college class "
        + "teacher student book english bangla language learn practice speak listen read write watch play eat drink "
        + "sleep wake pray namaz allah germany german dhaka bangladesh beautiful premium keyboard settings").split(" ");

    private static final Map<String, String> TYPOS = new HashMap<>();
    static {
        String[][] pairs = {
            {"teh","the"},{"reapeat","repeat"},{"repete","repeat"},{"thnaks","thanks"},{"thankz","thanks"},{"adn","and"},{"taht","that"},{"wiht","with"},{"thsi","this"},{"hvae","have"},
            {"jsut","just"},{"liek","like"},{"becuase","because"},{"recieve","receive"},{"adress","address"},
            {"seperate","separate"},{"occured","occurred"},{"definately","definitely"},{"goverment","government"},
            {"enviroment","environment"},{"accomodate","accommodate"},{"untill","until"},{"wich","which"},
            {"thier","their"},{"freind","friend"},{"wierd","weird"},{"libary","library"},{"publich","public"},
            {"realy","really"},{"finaly","finally"},{"usualy","usually"},{"happend","happened"},{"tomorow","tomorrow"},
            {"yestarday","yesterday"},{"mornig","morning"},{"evning","evening"},{"peopel","people"},{"becasue","because"},
            {"dont","don't"},{"cant","can't"},{"wont","won't"},{"didnt","didn't"},{"doesnt","doesn't"},
            {"isnt","isn't"},{"arent","aren't"},{"im","I'm"},{"ive","I've"},{"ill","I'll"},{"id","I'd"},
            {"thats","that's"},{"whats","what's"},{"lets","let's"},{"youre","you're"},{"theyre","they're"},
            {"weve","we've"},{"youve","you've"},{"couldnt","couldn't"},{"shouldnt","shouldn't"},{"wouldnt","wouldn't"},
            {"alot","a lot"},{"aswell","as well"},{"infact","in fact"},{"ofcourse","of course"},{"thankyou","thank you"},
            {"goodmorning","good morning"},{"goodnight","good night"},{"i","I"},{"i'm","I'm"}
        };
        for (String[] p : pairs) TYPOS.put(p[0], p[1]);
    }

    // Expanded everyday dictionary (original list) for spelling suggestions.
    public static final String[] EXTRA = ("repeat repeated repeating reply replied answer question ask asked tell told say said speak talk listen hear heard "
    + "understand understood know knew think thought believe feel felt want wanted need needed like liked love loved hate hope wish try tried "
    + "help helped work worked play played watch watched read reading write writing learn learned teach taught study studied practice practiced "
    + "remember forgot forget bring brought take took give gave get got make made do did done go went gone come came see saw seen look looked "
    + "find found keep kept let put set sit sat stand stood run ran walk walked drive drove eat ate drink drank sleep slept wake woke "
    + "open opened close closed start started finish finished stop stopped wait waited meet met call called send sent receive received buy bought "
    + "sell sold pay paid money price free cheap expensive market shop store business company office job teacher student school college university "
    + "class lesson book page word sentence language english bangla german grammar vocabulary pronunciation meaning example exercise homework exam result "
    + "today tomorrow yesterday morning afternoon evening night week month year time hour minute second day date calendar birthday holiday weekend "
    + "home house room door window kitchen bathroom bedroom family mother father brother sister friend friends people person man woman child children "
    + "baby name address phone number email message photo video picture camera computer keyboard mobile internet website application settings theme "
    + "color colour white black blue green red yellow pink purple orange brown gray grey beautiful premium simple easy difficult hard important "
    + "good bad great best better happy sad angry tired hungry thirsty sick healthy strong weak young old new big small long short high low "
    + "fast slow early late always never sometimes often usually really very much many few more most other another same different first last "
    + "next before after between under over inside outside near far left right front back here there where when why how what who which whose "
    + "because but and or if then so than too also only just even still already yet again once twice please thanks thank welcome sorry excuse "
    + "hello goodbye yes no okay right wrong true false sure maybe probably actually basically finally recently currently especially generally "
    + "food rice bread chicken fish meat egg milk tea coffee water fruit apple banana mango orange vegetable breakfast lunch dinner hungry delicious "
    + "travel journey road street city village country world place hotel airport station bus train car bike boat ticket passport visa germany "
    + "bangladesh dhaka weather rain sunny cloudy cold hot winter summer season morning prayer mosque allah islam muslim quran namaz ramadan "
    + "health doctor hospital medicine pain fever body head hand eye ear nose mouth heart blood exercise gym running walking football cricket game "
    + "music song video movie story news social media facebook youtube instagram tiktok channel subscriber follower comment share like subscribe "
    + "income online marketing service client customer product brand design logo shoe shoes sneaker fashion clothes shirt pant dress jacket "
    + "problem solution idea plan goal target success successful future dream life change routine challenge progress calendar profile notification "
    + "clipboard pin pinned message copy paste delete remove add edit save restore backup language keyboard emoji symbol number letter space return "
    + "correct correction spelling mistake wrong right suggestion suggest predictive automatic manually smooth transition animation glass liquid "
    + "available possible impossible necessary important different difficult beautiful wonderful amazing awesome perfect excellent fantastic brilliant "
    + "government environment definitely definitely separate occurred accommodate embarrass occasion possession recommend necessary beginning "
    + "believe achieve receive piece friend weird science foreign weight height neighbour neighbor favourite favorite behaviour behavior "
    + "organisation organization realise realize recognise recognize centre center theatre theater licence license defence defense offence "
    + "apologise apologize customise customize organise organize summarise summarize character paragraph dictionary thesaurus literature "
    + "mathematics physics chemistry biology geography history economics politics technology computer software hardware programming developer "
    + "engineer engineering medicine hospital university education knowledge experience information communication conversation discussion "
    + "presentation introduction conclusion description explanation instruction direction position location situation condition relation "
    + "relationship friendship partnership membership leadership ownership citizenship responsibility opportunity possibility probability "
    + "activity creativity productivity sensitivity flexibility reliability availability accessibility compatibility responsibility "
    + "morning evening afternoon yesterday tomorrow birthday holiday weekend weekday monday tuesday wednesday thursday friday saturday sunday "
    + "january february march april may june july august september october november december spring autumn winter summer season weather").split(" ");

    private static int editDistance(String a, String b) {
        int n=a.length(), m=b.length();
        int[] prev=new int[m+1], cur=new int[m+1];
        for(int j=0;j<=m;j++) prev[j]=j;
        for(int i=1;i<=n;i++){
            cur[0]=i;
            for(int j=1;j<=m;j++){
                int cost=a.charAt(i-1)==b.charAt(j-1)?0:1;
                cur[j]=Math.min(Math.min(cur[j-1]+1, prev[j]+1), prev[j-1]+cost);
                // transposition (REAPEAT-style swaps / teh->the)
                if(i>1 && j>1 && a.charAt(i-1)==b.charAt(j-2) && a.charAt(i-2)==b.charAt(j-1))
                    cur[j]=Math.min(cur[j], prev[j-2]+1);
            }
            int[] t=prev; prev=cur; cur=t;
        }
        return prev[m];
    }

    /** Spelling/completion suggestions for the typed word. Never auto-applies:
        the user taps a suggestion to replace. Returns up to 3, best first.
        e.g. "reapeat" -> ["repeat", ...], "rep" -> ["repeat","reply",...] */
    public static List<String> suggestions(String typedRaw) {
        List<String> out=new ArrayList<>();
        if(typedRaw==null) return out;
        String typed=typedRaw.toLowerCase(Locale.ROOT).replace("'","");
        if(typed.length()<2) return out;
        String typo=TYPOS.get(typed);
        if(typo!=null && !typo.contains(" ")) out.add(typo.toLowerCase(Locale.ROOT));
        // prefix completions first (typing flow)
        for(String[] dict: new String[][]{COMMON, EXTRA})
            for(String w: dict) if(w.startsWith(typed) && !w.equals(typed) && !out.contains(w)) out.add(w);
        if(out.size()>=3) return new ArrayList<>(out.subList(0,3));
        // close spellings by edit distance (only if not already a correct word)
        boolean isWord=false;
        for(String[] dict: new String[][]{COMMON, EXTRA})
            for(String w: dict) if(w.equals(typed)) isWord=true;
        if(!isWord){
            int maxDist = typed.length()<=4 ? 1 : 2;
            List<String[]> scored=new ArrayList<>();
            Set<String> seen=new HashSet<>();
            for(String[] dict: new String[][]{COMMON, EXTRA})
                for(String w: dict){
                    if(!seen.add(w) || w.equals(typed)) continue;
                    if(Math.abs(w.length()-typed.length())>maxDist) continue;
                    if(w.charAt(0)!=typed.charAt(0) && editDistance(typed,w)>1) continue;
                    int d=editDistance(typed,w);
                    if(d<=maxDist) scored.add(new String[]{String.valueOf(d), w});
                }
            scored.sort((x,y)->{
                int c=Integer.compare(Integer.parseInt(x[0]),Integer.parseInt(y[0]));
                if(c!=0) return c;
                // prefer same first letter, then closer length
                int fx=x[1].charAt(0)==typed.charAt(0)?0:1, fy=y[1].charAt(0)==typed.charAt(0)?0:1;
                if(fx!=fy) return Integer.compare(fx,fy);
                return Integer.compare(Math.abs(x[1].length()-typed.length()),
                                       Math.abs(y[1].length()-typed.length()));
            });
            for(String[] sc: scored) if(!out.contains(sc[1])) out.add(sc[1]);
        }
        return new ArrayList<>(out.subList(0,Math.min(3,out.size())));
    }

    public static boolean isCorrectWord(String w){
        if(w==null) return false;
        String t=w.toLowerCase(Locale.ROOT);
        for(String[] dict: new String[][]{COMMON, EXTRA})
            for(String x: dict) if(x.equals(t)) return true;
        return false;
    }

    // Returns correction or null. Preserves leading capital.
    public static String correct(String word) {
        if (word == null || word.isEmpty()) return null;
        String lower = word.toLowerCase(Locale.ROOT);
        String fix = TYPOS.get(lower);
        if (fix == null) return null;
        if (Character.isUpperCase(word.charAt(0)) && fix.length() > 0)
            fix = Character.toUpperCase(fix.charAt(0)) + fix.substring(1);
        return fix;
    }
}
