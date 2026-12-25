package de.keksuccino.fancymenu.util.video.av1;

import de.keksuccino.fancymenu.util.video.VideoFormatException;
import org.jetbrains.annotations.NotNull;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Prepares the decoder before the first video starts. Java first runs new code very slowly and only compiles what gets used a lot, so the first second of the first video needs
 * several times as long as the rest. Decoding a tiny video over and over again in the background gets that done early.
 */
public final class Av1DecoderWarmUp {

    /** After about this many pictures, nearly everything important is compiled. */
    private static final int PICTURES = 3000;
    private static final long MAX_NANOS = 8_000_000_000L;
    private static final long WAIT_MILLIS = 1000L;

    private static final AtomicBoolean STARTED = new AtomicBoolean();

    /** An IVF file with 12 pictures (352x208) of moving and rotating test patterns with noise, made with SVT-AV1. Most of the tools that videos normally use appear in it. */
    private static final String VIDEO = "" +
            "REtJRgAAIABBVjAxYAHQAB4AAAABAAAADAAAAAAAAAAnCgAAAAAAAAAAAAASAAoLAgAABWHr+edXzAIylRQQAJGAgghAwJecCcg439Uqz5vbv0PHQwa4y/ekE4VmJi3wPN+lhVUYSHrz9uNfiSsjBOenAJNrYKVu" +
            "QD0dEvwuw9yd7DZjw6qXUav95YWCAQxf8HLVP3HnNXQM4Mg+H36pBK5X3t0rkhp+Ex1I6iyQ/h9AN/iMSVCeQzH1JqRLb9wz5rJwnqdv0PsItu3um4MirLAT/tue8TtRSxaCJgCpwcLudKtVG4moCbv/Rnw9AeTZ" +
            "BGvhv89xU7TuOLotqhqSlahDLgAiIAP5X1WXD1vCDehQhmaOeSjis1pa3ixe9lKHNDCZ4mo40rN/sADFotVnTk0S2pOtBiNIDxTiu+pkiv0c/uhnWXg89s36b4/VrRTnRqy88n6Go1V0i7AsQNLD1vL/8xgJxSPU" +
            "23w3ZbBjn2ElDXflWz8sT05MKAML0AeLcFvpu4H88fv2Ud7NfltMaKn2hLc0nQW6VB+QS8Gm43eqequJCwnYBwNKNMiJ+KPAgia6uKvBZ7J4uewcRkPHIUlywoZzsrpzCjzscKdkLBiyyqIM9Eyh43qx0dP5iHcK" +
            "Lj0cP3i33FUUAsTpkkOD/iRd5X4dHK9WzZwMo/KeUyXCKupVRfmYHWDABPQH4PUfe5t2LsyJDAVfCQExSKKV2SXxPhwetDACUqzasGmMInFJ21pkCZzSacQNy08jJm380zcKoY65WpDxIvRHWBMTqnyuiGfPj/26" +
            "giMcSv3oMIk1qps4EpNYNcxcI3fzBRqT5oYH9hQcYzFB0vmne+KHHdyzxHj3A16ka1RMPC2GhuOtiYa9IUtlhA/4RSwxA9ubewFEB8z3z0eJAu6cpVMvwJZ4VttGY/upBikSInnM07ohr4bSY4xqJJCGlPJusZup" +
            "Rq545SdXWad3UDF0QIlwP0yfPJbUpfL6WI+9877BH/S3Y0L8go7m50V5L+XbP8NOLZ6+ZcO4A5PTvx2XHl1skjn0Ug9NdN5UDkmxolyON24dCOoMQ6g8NM15iomav7CVGFYpzxAoGWnNQ5C0A+YPyMd49YiwY16k" +
            "VL3Td/vPUeo7wfGO0uRTPJqixRzoDbAVzd5qrgDflnmNj63fegVYEw1D6bojKvXsOp0cbXknBlOqkg3a/RymiMQ3SrEA8AqgX2louk2BYEZgrN8KsuaKYlpgpMFjZS86a0WWY7745JdDbEbIL6PFaUBH0k2U1myY" +
            "jYa6ACUb9X4DAqC3v7qt5DwhaEk64mxh4zGisJDAyoelw8Asd2pbFkCiHiEOxE9LY7UFIwaZLm1Ds1RNXX/IfmcMy4UKj0Xi4s4rFpQyJDGvpZejmJpMDTN4GMvHO9+1b2ou1Xzp6cIoK23AXzlS+Wvr+d9Jms2T" +
            "2STAZ1SAiTqxNPsxRqGTZHdNPFAgOK0RFcBph45gOR693Oae6ksKuR7HdDrF29YEMPf4/n/b/gOXoUc/BIG4iFlaiXauwUyBRcGsGGy+nos1E44GeXCyxbo1Vom7ctGy9ILbVTA9ee04+SkVfr+Z7i7WLtmqDU8r" +
            "7euNtAACpXVxJdgdsGTO79gTW9iLbtPxVfgfZ/ebJO8nDEJFwL/lFY5sd0OQqppNZAPsz9VumCQs+c95a3+Q7qtiNcvC4ypQ5e/7PKyZGMommFuAs3N/L9P/WSursXyKieRLjauKkzMCRvmFEXhekvDTF3cwj2+f" +
            "nipd7YC5/QjkVQQerc1kMZF95jMIdn47GvCYhrrv7W8D2ZMDrOmLfqMseyl/UCIVN6E+JTlFgUYWjQgVbx151ArDdcCNT9/hHsegBtWu1Hd/5lu+oXKRrNQaBDUyGC1sEZzBqufgF2N/A00cOtEbhxKNGdGMHqP2" +
            "6u1kMtXeIFtr+MbPZn0wvOVAqElzKOqJLb/asKomSwTQMWq/GRdrD7lqSNwpHFJBE/nD/MtdHw++gq71YNhW8xz8PEmIf5R/8I93M4FadyHQvbtNgaeyWEdxIMfWSXwgA+C4LRQWCKa9SAuQrCa01rvHOxeSegD9" +
            "xzx7ndX3R2IAkWy+DNPiqLOc9O1vaLnRIzUx2wagnNqgip8Km0h0WeEwKh1C/5zU502V3FVoq3nHgV6mTlj24lQyIvuFCup2bQlAct7+WIwbCXYZ4SAs9zZxn/QlyFzClKtlYrUqe1I809Fi4Rxjf/3d0EeL8V/o" +
            "LtCl+8238a1+GJuVNY2dxun/TyqamAfnwdTBXuhUZmCSDC1hesKFq3pxEHS+I6XXTHJGHEvJq8cpKjMmNr50L7KowIZny8njknupiTvGqUKqnWTmlCKPqwDuO1tbg3hTBlOX6gffUk1eTVrccTr1htjkaKfOmEmh" +
            "QOVhyjSEt4woHp2JF0NvuhiZFwG/IC6gWbka9HmEwNkB+KGgaiv59CVypC6u5E+bAIH4xLERZraC102Sb+aLs+i+zBIz9ntl7r77YB8a0Fjacl63r7tIdKbjafh3ELmFZNUM49CLoWV4WhhynSxyrJoLhkk7ih8S" +
            "ZROZ6xCPedPkKFNKhOvZkc/EYN2nawFdQNJ9ol+VW6pYDRz2jdmDlBulnMh1Nh8rJqwfMtziYNlr/u1sYNyBlEBHnhhJMbcI19dftxIo1zMTEpjJ7EkpiCA5wuI6roggJmGt3TrethGyvm33lCCvneHHgNRZz0Gd" +
            "vPDrbS6bk3hT9lc84Ul/83D9cbYygYLG39+aIOfKq7shfyOARvhloj1eGcsG4LzAH+IcEuMn1SYzOPOFHw2z0GSi63Nvr/IYAbKOnM+4M0hT1My4vFMmFexEiKZLxEFUBgk/vMs9QhqD1C7U5rYo/32DOE6s8pet" +
            "HkPS7R7K/RmLpCC1W+iickraiA17ZCURUd5ghArko9ELMuWQmV4NbIvustV73XBoDTvaqrgHwqhfwzvamxgAHI50nUAYC6WLTtZWbLZXRmaZZoIjeMsyDHloCV1reHNU5czlLP15K2F+tuuEoMLIw5/TpNaSdkfa" +
            "Qc0URulT5ozIpisqg6czoIpR8yjl3dVA2YkCji/vQcIrke0uitvo6xnriLJgkYiFz9No2512X+uveYXuOvzfWQoODQGqS/mHyZjzNo1ekZb/beyJvYFRsKivdIuXCFcYPKtdZ0NhpiVmLQLH3g2O6pu0DCOvtn8U" +
            "pDenv28AdRPXOYOLWieGddHXKaPcT4cvOUjEpBR2RmtkRlZw6DunYuqrChs9cA+tzSWRBqMU+wBAs4IVwR+DWCAFoWPw5xnZ06t+05hXVgwtdEdSEVyaYoTUtNLe+j2l2VyEpZ2XYmgn7vH8vJEVfVc2JgkK1Xsl" +
            "VGjIqDZQ0Cb7EtK79ITgeUWoGEU7row6mQ+qdUI/QmPVvItiJ8mzehZMJfM2IDvUErfjkgKbvcYpO5ZXmYUetuT8D9ezjwePYfjcV33f6bnyseWUk6zKudq2ZSZqJbgyLdcK4GaoNNKkQkH72F0ayG3ok6YXpa4r" +
            "ylblSQsAAAEAAAAAAAAAEgAy+gsoCABAAAAdKEBhhxwJecCAA4AA25CpwIZHDPU05jhysN73zPXU1KnvFFRcebeE5yARWhGI88ibUi1SnAxiZsQ0GqmgBzByitGXWWn9hO0scXlCFROr3Ton9SrzkQ5ZPXh6c3uz" +
            "nCOABfBuh/pAfn3jYRsv4UfklSmwr4RwwptCVIN0lCqGdI8uaqKV+Mqov6IwYN1FVQ9Jc3FykcpzRUL0pvzQdzJ6FWyp2xL7X9IshB7K9xfTFabXLriCG7mC/6yi7jVdyd0W3JMscgU+x6d1tvr30SbyMcLm5x8R" +
            "t+a1X+U1EtxV+hV/vvHTz0rVJ53MUUfA/KOoZQtf3AJSazXt7AYUKlNaRhlfjty9s5ICXU8V3q+6IQS+aycWVf98R8qDVYVtUT9DwRsl4Ui+8SABs6ao/P1QAzt+w6x4F1Sf0oVliduHwB3ktqT5584DYUtKM/9r" +
            "bj1VZCdYFC/OlPAk6tkOFnjG6flaE2Ej9QdV0HkK2nbHiT1ZuU5TCe22ihNBUSXb6v2b4qe5desIZKVt8RimvQyLxyzRU5MrBlenaV37Oe07s9PCPJ/EUQByuVEe+nXwGGh9SX630z+4irWk342ueVMpTQfd2sKh" +
            "eC4JFfv1SSH4rlnxm2OKbfcEgWU+O1aghHB+bsV0sSbwpFZKBATRNYzHszZyMNmyB5b/gUJJpxtsyvms1H2CFFie3Dy9l5PYIOyKsni1CworizJFAtxl3U6/puDQFJBbZBrbS2e/0pA86YYbuAb/aeUyb1ygz9mL" +
            "F247tu486A9qwZZHklIoE9eOjkTJj6o4CS/877fBtv4ib/0Wgsr7hus6V+RW9orkWYzgwKzpJf6dDjt5FU/6PbrsafXQfI/Serfe35lbOc5HMmlvH5eKSH2gUK7TNKlQptwU8MmoNI+O8mxX3xiCh5fjOylynmHl" +
            "8+yT6lLivV2xFC5ACnDLGTCuHZRCrKp7LoRTLzGuoGAdr0sYVSjLYhsxmvUo4B6OMVCL7QrBuX1lYAxNbaMgEIPOVAPicFX3Fo9rp/6g7Vjgr38GJnVc3nwWDVLBYXJC8WEe4Rxm+TKtbToSGFLZVF3yV8jzIliQ" +
            "lFXU5pA8vUSjA52TGeJ1NANLcKnHN+TLPemLbfjHscMdkUAtzzsOrvrBlcigUwqi9x0gH4WQUqBhjz0bTRVal0cvYs4FOflremi0mBoeELq34RryqeXdNCVxv6peqHl+kOFEODU9lsAqxar499SycLA+8dw1r0LW" +
            "hu/7/0Wzz05PdjtsnxgpU5OcGe2OPyT1093lN/irfLl1fMfcsYSpELjZy2dSGsZaC5BVbFlijnIjc/tE+tJMj6Ntfxp4SsikweP3xMsfbCG07l1kIZlkkVxM/gCxALkw9qlEGgc5+m5wxWDiuXhl8TutjrCR3qY0" +
            "9s/PPBu3fRbwo1pwVuOKsi2Fw/vGcGvlFB2HX94r3JXdcLYSX7yhKrnKk5BeQbirKjWKs5pb1Gwmi2u6F77OY7oXiFHizqukZs5EtekrS9FkAWPCi6iZrpQnqdiudhNOLZJjwoyMcB69wBSalOVZ73gpZoHqA3VH" +
            "ZwsybKZlQ1H5qCknyRJAYM8IRmFgqZ6H4csMk/izoTGhOcNOpqSta5zZaLBZWN/W3ci+5K/eNgOwF61aLgfFp5LyxaqNIamAPf/W9ljiHis4TgvZkJlIWTVNcm7X6pLaD+BxGsjIjM8seanhoESFuTVVCGNuCRUw" +
            "se0fvj4erpvF2lj7X5Ylv7Namqn4IR9oWJ0AQ/gGBh31wRC5GysW1JY5tlnhJOFxFrO/6d05DxUV3AIB+AjwYkrgDKzHFVvakd76u6pg2m8mMqWwjYmNBV/CojWInJ15b19FiOPtZij6C/SlUntLAeGuqCDgFuSr" +
            "V0qXbUoTUH3SiPjXhX/AricPRtgjQ3e72rc5H3XVYOJouTeCtw2T6Y0XjBKhAy18YfnGDTtHzRZ+5KN4iygz87Cbx8eaNOzf5aeCs/0xA+pN26Otc+/IB5XAKyDwPMxrnEw+E4KxNrz+ks1dmW0yowYoBAIAACSd" +
            "K0BBBZQIecAYANmy2wFnvx787hb9CIp+K2jk4OANxy2IxM1BeeVl4GABK32YcOilOpuafQrjjGerUdu2TkqsTTWE1LrFcCaqZNLC/cv4nbzo1L6F9G7EK/pvj+hwxo79REN4kxKXl4+iRjBAtxUjqxoaLijgghNF" +
            "5QJXXMtUb9vsqPRk8z/z/Wm6LoK9AncyAoM/fzhHWgRFLljaJBxbEyAkn0EMQQhbGRIcWyb9z7hgcilh5e6K8gvHKvJcFhdWRXJ8Vj7svndivjkLrugc8CUxEjEAxT3Q9VzJdRzOdXmFSCChEPBAuvLS4G4emswQ" +
            "DMGI9q9q+dkW9oRvGofmk6Syj81bwBCKtpcDnEjyPrMQ+Gd/eeNhTz7ikJf8JpWQIbxc+Hd+k8TR8S6uEiEzftiW5HzL1cnt8Bu/sRBRLAExpl/d2ubKL8NZwbQcaFuutr9ZhlzU6Fc4GLQ9utH4TIapo3KymfBR" +
            "v9G6uafA8BCMJZh3TltTZubf217Ynnj49LRK/R94AxUvuwPDkY9INtZoiMU72AoHymhqQtzig+1Uh9cvVm8h0OHYoU8wafhpLC1mNQuRy0ZlGz/5SCmBEdMtGp3dCTfuwFxS2KHiDsRN6ObgMoVqjltB6PxxkXja" +
            "f9LhfkGnYCam91Iw8oKFa5ChCNpfN4ayXC/1Tx+HXgL7QTZuMoSetOZJRSh1b0O9fbVdlXq5FCiPZJbPK98wVl0hKlqhYb32r4VCu+m6G+2medynnzIfTX/o5Ii7xim8D+EUBE/SDX7DprVAQmaV5x2Gk3DrlDqQ" +
            "S9HW+IOpWAhcMUVWAFXp1BZX10DLytENarXWkOulvtAqs6mSAGy8yfICCXaLWIgDtB41l0Dce4rwNOQYslnd7h5dOVBeW8+TNS7vz0brXT5NcKsc2mKEFyHET/llUu+zf4gBDaCurRF0n2CzcAkrtpLvbAVsppMW" +
            "TPDSN61r/OcJsUbaHQAI9fGCEax0GYMhHZNd23w0kZf0ZBYLUeAyyTAlrIi6UIhlVM6SzE49w+k6R0zlV9u+gfSWv3H+YEwsac+R4DL0AigChAAAhh0wQEEFlAx5yDYA3tMZ6g8n4wvHNzLxw7sCxm6bGeQ60mYi" +
            "DtjNLp746Uxopzq8RMiLRW4ONtMRaNHboC4QaujVMXIi93AtwB0oFI4xRHV722usGamX7Q08y/OIM371KyLdoi7mj1HZ0eNmJe+d1IFhUYUNIh83yqoPqq4lfkHrJ9PFlAH5xj3z0FHkf0VApu/G4FmwfZGBv031" +
            "HKYqUotv/D4sR9pzJReC5fC8kR/sPUYo+QebccPVRJ+cIxctJE782G7X3HS5vC5+wFBAWVXcmlHG+avMgwgz9eWkXCvCXtbOSkUUhRNWzWrEVfZh8nQWXrzCd1b++rCYJ4Erblxu7elmTi9XAArHfR5Wm0a6rM99" +
            "HVH3Da6Au2oPm8LXUpPNEJj8akT3mizgplnEe4pKT455xz1pi4YNLMIK6+WR6rhcyzedMIqeX2lijx9lDIYKrorXeTNfYIZxzVYi1kX0cUnVUmPLdYsWfhN0gDKqATADEAABYTpkAIokEBjzgDAAz4xzbjOjpdK3" +
            "8/oi7Tqru9HbEXDdyEy0q5D+r8RwsLA6Q3RHKwi9FU00ijbs2r6upW7/3FfwiyEAYtSBvbzvtEk21futUSR75NxvSixXuP6H9DBYOXYZ9T1JbCZ+4ciK9k+lkjhB9j4hL6q8wActPgJvNhgFAbqdqom93vzVocSD" +
            "ncii8g2GbZdywzgtCOGqIiERQDWNBY7QBQAAAAIAAAAAAAAAEgAaAdihAAAAAwAAAAAAAAASADKcATAGkBRrDDpkAIokEBjzgDAA2FoB8WEybefAMonPzHJNjAQEqX3rSBqyFtuq+Wdb71qFUPvwl8J8UKKADz7a" +
            "bW0BzXuGAoQMKsej8cn/b7ysXtJjpI+kSUgZVJ8b/2wcMLGiQHyBahJdWBgkyh2f5RttIteSAq0XM27A0ZT6FXffm72UaiMwa1OJr+aUUrcfRUWTPw/86p2Loq0FgQUAAAAEAAAAAAAAABIAGgHIOQIAAAUAAAAA" +
            "AAAAEgAyjwMoBiQJRCSdMEBBBZQMCcAYAOPoXd5UV22AdC4wIxzH20NjTx98bZleBs3XjUYjWlXjraCCt+0Vrjc/ixLa5PcPyzu2IJd1TXSnXhZ4O3KAXqIhOOCvrRlyTWMpkGqtniHhX98A6TnkzDWJB/BmvQZ6" +
            "cQgVJ0PNwJlh7+iHf+rQ+qP4K2nXPMz8lXaULU78AgrScgb3Pg5NdZ3RS6snf/QkyE+Enp5vX0XIn1/5fW8V8wGgGHaQzG+j47gX4HwbW5rcayQjCa2Rbp7IxlrXSVKkErmlH+KQ0YJ/nhmewH6ya8txHWQ963/+" +
            "N2qHD8OKi7ytzpcrxtKsg4lbk0vQzL3RXI3RhjD21ignlZBq23cv8mN5uOWxEduHtuz3TAr7YJFFoE6dQwDOBH84UbLCcInnf9O96+ME97Nrs1a2fd3CdUsr26pt5qNeeuwLMw0lW/4UGrrGq3PpCecBbj1LGw2x" +
            "qMpy7hvrrgrwlCy+m+kZ3juhe2xeI8qPfH4GU9NBM1IMRUoCzF/93ZBlOBSJtYAyogEwCpAQaU06ZACKJBAYA8AwANsx5/CTRslXYFMFuYlITouJCd6IR0iPW+gnWHkyb45CYhxaB32DotCGhFxj3OrKj76BD0ur" +
            "Xb9WDnVrj3IGOYHHAOAsjSSOC3epo/jxvO/2gY8ikU+04tODhGVpDf02Fm4otZbRLtGOu0WG9IxcsDjXcA7RuLeXUNgzBSOg+ttVwASt52QNXZOrLV+T6kmJKMAFAAAABgAAAAAAAAASABoB2KkAAAAHAAAAAAAA" +
            "ABIAMqQBMA6QFmpJOmQAiiQQGPPAMADmk8H9PD86NuXsj7fu5ss4QoPFURHWYAyuKciEspYsMNuZEQd+aB2puHiCIBfnJWEZpluS3AIfOMLP/jyAH2J6dgpb1NijCdhvknDT5X2eT/mtxXcKFfuaQSGD8Jo6SQIl" +
            "Lddk0EqoOQeypV1d5mZNH7dWng0Wa/eLROdUMAdkavaccZAhRJymk22NLMXsSL8id2gFAAAACAAAAAAAAAASABoBmPYCAAAJAAAAAAAAABIAMt8EKAoAgokknS3AccbeCHnAPADWQY6LCEnTKmF8OllzkaWDEH9g" +
            "/v+KPSC+KmKzjmAl8zN/6ls3fH873sK7JhMPozO2KzqkvYFEaVPriHiVffoH6HrQoVlA7YYc9QCccj4CmuUt75Otae1bu3gKCVZ+Sx8bfiUUX4m+iQoTGsusisaNBAxwT3wmMqinNKa7HRDjRhB65byAcyKidDFj" +
            "2wXY+iu/3ek8HUuXklaIm4sBsz5Th1t72MpKK+fJZia7pDyhnGcPkMyV16YCsEezHFNf7wyEcQRVU2UKL6XbvKQ7JI93pbLl17vPvtIExD70PwHRVEXu74Ew7XyUxdUML2FB49FyEQbHBSMYqHMScXMuddqC4wib" +
            "eSS6aVYBRCDZhq8VtP7doeaHrOk2XaIrI2L7odKdi1OIDXDqmAhAdXxtUQ0P8CfuvC41v8LFMKkDJbtR5WBzPo3yEbg65OWjEpqP+APpZPSPBaduIUe39wp4f+ND4fFMUe2VPjKjwt7UHYFygXT6Pm0LRQ8Hq5UJ" +
            "mayiaRP5FjdGK9g5606JodPm9C9jOxV47TCQY0vmV+69nDT5d6or1/aX2+EVEgD2nM5TiDRRsRIYtaLokfdU/d95VvIsmKlObyfv/LTxMqVQlDEJQ+PxqvMW0JbYGBt5hnmGJLruyWQx46JdnckWplVadUarMdt4" +
            "felWhGoG+SweLYrRYBJk3p+tNLqU3K/isSaLOJbxjxr1tD6b0VkpzOF25q+iM5qg3xSgQv/gIujxBxJY61dcA3SElggDNF+rsbxGJL2TwbEoPsPYbr9ZdqPrgDKPATASQgYCkjpkAIokEBjzgDAA4t0S/Ot4jc/b" +
            "GHtqC6+zXhAoVR87zjR9vMN2b6ToZSNs5euF1IcM5g/pm0218FcKQv7OPeCEJBxiR2vlhORWsvfGeC/slY2V4X42QXPDa5SWCiLj9UU54404wOGlQhIX2ZxEdR9WkGCUmft6IA5hASjn4j1U3H+SDNS2V9ogBQAA" +
            "AAoAAAAAAAAAEgAaAagGAQAACwAAAAAAAAASADKBAjAWRAmUkjpkAIokEBjzwAAA5mep00sf6HEVXjxRlQQByuHs28Vglzn91ONgh2bKBxaOlO8aOnlQY7CwRIErZW/hWV3rNe7bBqNf9lfaI9NU6FP5TvMTtf6N" +
            "MKiYr0D8ZDb9nbW5XzXs7Z701jfyx/XAbbaovtayUxsIkPSAONRwD4ILa3xPlFUuylBlCcXT/ma95gLGXtYFeG0YiYPdQYesImuyXU58gnzrMZWkvDwlPMlDmaT0ZuEGH+Bx8qfjIC2wIlntcRfBw8vV+LCP1bmr" +
            "mzdu7cI+VMDoTGCwyEoCRqJdnR8qaWJvDKqDt5hpNx/aBod4VS2b6/5m92jaPvqA";

    private Av1DecoderWarmUp() {
    }

    /**
     * Starts the warm-up in the background. It takes a few seconds and stops as soon as a real video gets decoded. Only the first call does something.
     */
    public static void start() {
        if (!STARTED.compareAndSet(false, true)) return;
        Thread thread = new Thread(Av1DecoderWarmUp::run, "FancyMenu-VideoDecoderWarmUp");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        thread.start();
    }

    private static void run() {
        long end = System.nanoTime() + MAX_NANOS;
        List<byte[]> packets = readPackets();
        try (Av1Decoder decoder = new Av1Decoder()) {
            int pictures = 0;
            while ((pictures < PICTURES) && (System.nanoTime() < end) && !decoder.getThreads().hasOtherDecoders(decoder)) {
                for (byte[] packet : packets) {
                    decoder.submit(packet, 0, packet.length, 0L);
                }
                for (DecodedPicture picture = decoder.await(WAIT_MILLIS); picture != null; picture = decoder.await(WAIT_MILLIS)) {
                    picture.release();
                    pictures++;
                }
            }
        } catch (VideoFormatException | InterruptedException ignored) {
            // Then the first real video has to do it
        }
    }

    @NotNull
    private static List<byte[]> readPackets() {
        byte[] file = Base64.getDecoder().decode(VIDEO);
        ByteBuffer buffer = ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN);
        List<byte[]> packets = new ArrayList<>();
        // The file header has 32 bytes. Every packet starts with its size (4 bytes) and its timestamp (8 bytes).
        buffer.position(32);
        while (buffer.hasRemaining()) {
            byte[] packet = new byte[buffer.getInt()];
            buffer.getLong();
            buffer.get(packet);
            packets.add(packet);
        }
        return packets;
    }

}
