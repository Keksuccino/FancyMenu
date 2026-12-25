package de.keksuccino.fancymenu.util.video.av1.grain;

/**
 * Gaussian_Sequence of the AV1 specification (section 9.3): random samples of a Gaussian distribution, which all film grain gets made of.
 */
final class GaussianSequence {

    /**
     * All samples are multiples of 4 in the range -2048 to 2044. So {@code sample / 4 + 512} has 10 bits, and every sample takes two characters with 5 bits each, the upper
     * bits first. The character '0' stands for 0.
     */
    private static final String SAMPLES = "" +
            "@>D>>CA;@O?;A;?@8O@6F=AHIHGIB4?N8K<O:9?6>AF8@L:M=@=2A3>1CK>F@;9KDC;>CM>7@3E:B4<9GC?7E3BLC<>?:<>@GJ==E3>N;F;9?OA@>9>NGJ?CBM?8;4@O" +
            "?JC3D7?M?6E0CDAM><?;BL;L:7AN8>9<DHBN?A=G?F>IAO=GANAH=JC4>3AM?A@C?<AED5BEA0?GF>=8?A=N?8;7C8:@AG>=E0>HIA<JG1BD@5=<?89JB<@<?I6<6K<@" +
            "@J=G;NAM@?8C@0:?B3@KBI;GCJ=:>NCJ>?>8E4>576@?@1A3B5:G=2A:?5CD@2D=@@ALB==E<L<>>N@>@N<J?3C=CN>6BBFC>G?;F4>FAJ>8BG=2A0D>@H69=HB5FDF@" +
            "=6E4CD=0===7EF<OA8>@CEB:AHA39N?7B6@1AA@;?G:NG9@4K5@7D4F:F1@5B3@F===I@O=0<@AD>77K=>E5BO>K=EDCALD7@7A2?:<CB0B:86JN@0?DH8>NB2;L7;DN" +
            "<7;<=:F7@O:I:0C1J4>6>A>>=H?OB=@I>FB0<3AC<1E2>NBM=L?285;F;G=0D9=FC;?5?N8L=?>8?:?4>9?7GI9ID9BJ>:A=C;>>>;A5@HA5B7AF<I=@@N=E=0;9;A==" +
            "?N>C>DE>@M?:DM@C@;;OAL><?F@I;<BF=C<?>7@5G52:>N=;9GA3@:D0BEANA><5G0>IG9;3BB:D<@;6:4?7D<81A=9H?@@CD@H;C3E5D:?5?IB@;3B>?9?9<:B3@4D<" +
            "D1:H?CCK?7B1C0B7B9B<>K@F>JGMH:>7A9=2:EDD<NA7AA;M?@93A8>DDOE2C5<M<CFHC:::GG;9G2;<B:>8D6>D8JC=?DI693C89N9B93D3;G;C??>G?8E=BK:C83??" +
            "B1<8FK79CA===8FO7@IA:G@3=GAMCLBM?HB6AB@L<B?8@6:O>B@><DAH8;B4=OA4<CC9BIBK;L@CA;:6=4C5:4<HE;:D@BD7C8@GC?CH?>4NA96K??@6C:B2H4A08L;M" +
            "=7@@FK?M@1?:D5B4;MB@B5<1G;@6<L?2EM@?AK<I@IBN<7C4?7:7?5=OBB=MAH>><HA>;9;C?KB:@?FO92@?A9@A:2AF=FG2=<?IC5=7;B><4><0B:BB=6>G3J9NI1<E" +
            "A9<2?4@N>:>K=NB=@8@@?>@B@MA<?@=LCC;J9L=JBG@K:4>OD3;I9N@M=F6E=H;DH4<:@M9<79@MDOE>B7>DGNAC98:N>2BIGC;>>=B2FLD4?J>B@MC@>LF?D3AE>;@=" +
            "@3ABB3<6<K94F>:H?FG3>2CMEC;@CK;@@4ED?5C0@OBFB6D@<3AO@J=CAA>A?NIMB:H26EC=B?BM<D>>:KE@>8DE>OB3@8<?FM@J84C:5?=J@16LBLCGE>B;?N@6A=;<" +
            ">?C1B<CMEE>HAM?;B4>0<GB@AD>L>IA7BKCA@7D7B?AG:O>2CD@BBJ@8<OCL:F?DAD?3<J@?;9<ND99>F4<=E4;H<O=NG39H;3;7;BD?>9A9B8?L=CB=?4;1:2B6:IC<" +
            "BKAL>?DGBEC0AADD?E<3C<;?>ODO?=C2@1<ID7COBB=7?G@4>9?@>2?A@6>@BLH4@G?J7K?H@:@JA5A@>N;N@>9D>8EGC2BIAE?<<F84=?DC4:D@CC9D9<@>;??959?4" +
            "<4ABBK@=>M@<?D?A@E@B@:A1=7=M?6=I<KEG;NA9=D;I@NBB?=<=EMC1DCAK<C?>>D<K=A>KEC;9C5?>?:92??G<@F>9=:G@CFCC>6E@@NF@>7E=<1A1<9FC:5=5?EHG" +
            "7<7H@CC;D::C@?BI@H=0>A;7;@EHCOFOBH75CN?J=8BABC;:=BB9CO>L?NCI@<B7=O>4B0?7=G>=?ECF>=G3>A86>0@GI3<ND=BIE3?I93B0CI>@EN>DBN;M<?<CFG:8" +
            "AE@OCN<9CE@C<:D::C8D;5EI>4C4A1@5A@>?B2:I83?AB:=A9A@C>IB7:0<@9@A5ANE3DJIEB8=><L?1DCAGD2:BH2F0:7?9=LB:C@<<C7>>C2C>>>B2>J=OB@H2AFB@" +
            "?N?@A782H?I5D6CI<DA1BM?C>0@E@M=8@<@MB<=0C7G7=ED4DMA=E2@;8;>9J:@<BCEKD3=M:<D7=KD==:><>?C=G0@F<NA1@D8?=HD>@>?D<>FN@2D:>I=GG=B8A0:=" +
            "=GI:>JFKBH;:=O9E<;?I?2?H?EJ1CLA@CDB>?=;O=1<>83?DB=>I@9CK>I9FA?LM@A?2?3B?A8>MBHF:<HDDB?<8@>D4>=;BBM>6EL=:EJ?OBA<H;:F0B3>2?:>O<G<D" +
            "@D=HC5=A6@;=D2?5@G=@BL<8>:?9M6=EA=GO>DF=??>7=OC=8N@5@:<1C>:8B>BCACEN=3EF@H?K;2;N;DBDH=?@;KF2DBA@C3::;NB5>A@D?C;7>1?DE2AE:DAI?C=O" +
            "C;<I=L<KA=F<9I@<A6CI?:>:GGE>A?;LE2?3>CB?CG@3;C@HCG>1=5=2<ND;>0;@B1=8@N?L>N=O<5@BD;E5DADJF1C=C:?H=?63C8=??<G6A8AIEE@8;O@@C0@A?0A2" +
            "ALAN>=??AO8G?2<8;3?;A@FE<K=H>OAC@IA:??>?97CCH>BO?<AM@0CI92@@A>BHDFCCA9DG>?B@?@DC>BAI@3BM@<9<=:AHAD>>CIA0?KB4<;9>C0B0:<;N<<;?@L?2" +
            "E1=7><;8;LE@D<<FC2F?@:@EAB>J@0>LDBB6?2@D;E8=>?<:EE@DA:?H@FA8:D@0A8BIBM9NEI?0E9>2<8@1=5@HD8AJ7NG?AKBI@5?FB;@6:G;;A1HH?6D57>D>E2C?" +
            "COBOA?=2;9KDC:@6EM>9>@EC@NG6E<A:@;<=D>B7HNI2DFC:FNE4=7=@AGB?>D:;>A9D;3=9>7=1GM<?:KEHG8C5:B?>=M91A0A>=:9MBJBDC4BFC;D9?4A2>7>:9C;O" +
            "BE@G>N@M=EBN>3@I=A;N=I?MF>A9;G>C?0@M8I9AB3=4;?DKA@A8@02MH;C:?B=6CE>IEDB8;LD;=5D9>KCNB?A6:N;5:E?J=2=0?58J7NF0A==N<163=O?AB;>4GGEE" +
            "=2;@>;:8D;A@HA;594BN?B?O>:?HFAB3C3J=FH;:@I@><I?9BIA=FM<;<CB9<O9G:@9>BL=9A3:;L0G;BM@L=3C=<8HLB:?H>7A1?D>9FI82?A7K<<BBG5AM@3:8=FBJ" +
            "CE=2?5?9F5BL?BD8C4:H<GEF@4B@@;=I=19ICJA1AC;;=3@F>J8M;1;A;4?3:C>>?BB5?:CI=?G=FHGJ<>>B=KB9=FA7E9B@A8G3?;6;=H?3B1=3:OEG:3?8@EBF;NBG" +
            ":DAL?;AF7K>N:G<M49G@?FA<A:KKC9<2=:=5=6I@8E=1>;AO:K:?CI<A>JG8?2HFCG=OD<>K=:@K>?AI=HCND<=>?:B884CC>7CE9?>?@CC1AJC76L:=:OEM>E=7<2@M" +
            "C<D4@<CG>F;8C@A8;K=L@7:G?MF?GECBD2@J?6B0=:?O?I=4?C;M;A;E>>F0HI><<0A<AJAN>K92DG;:=DF9>I>;CJ>@9G>0BL=68K=>AI>4<@<:FF;E=5D??M>I=4=;" +
            "C<AO:4>JB8B3;?9<;<@K?=AMB>:=DD?<C=BJ@1>2A8D1DBEG@;<;=J=G>I;=@7B=G4@6@OA7A=>1G<8I9O;N<E;4B;>;72@8:;F876>;5N9<A=<HC>A@;@9J?=7B@D;K" +
            "=8>OBO9CA5HFA0A9CBE?8IA4:I=0E29@COD:?C?7:LAD;BEK?:E:AJB;A@<J83>J>1=MB495:J:N==>N@4@3I0?IBC;JB@:H<==AD5=OAI?FH79DA=@F<4;E:H=4C;@G" +
            "BIC5<JAOAA>D;EF6B3@8BM@:@H==BB@NBM8O?FCF=N;<G>A0E4@LE6>6C9@1=:<<D;AM<H?HAO@0<IA?:BCO<9BA7>E4=BD<B2>NB<A8?@;?ANBD:<D<=9=H=K>?<3FE" +
            ";H>576889N@M@>@=FGFMAE?MA:GOD0;FG7>KECA?A9=;;N>BFL>J:F><6O=E;L<:BK@I:67H?HD7B6A4:G?H>6=J>8@HD>?=A;A5A5@J@8=F?HF5?<@8?LB6B8G<C;<7";

    /** The 2048 samples. Read-only. */
    static final short[] VALUES = parse();

    private GaussianSequence() {
    }

    private static short[] parse() {
        short[] values = new short[SAMPLES.length() / 2];
        for (int i = 0; i < values.length; i++) {
            int bits = ((SAMPLES.charAt(2 * i) - '0') << 5) | (SAMPLES.charAt((2 * i) + 1) - '0');
            values[i] = (short) ((bits - 512) * 4);
        }
        return values;
    }

}
