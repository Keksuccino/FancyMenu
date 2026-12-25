package de.keksuccino.fancymenu.util.video.av1.parse;

import de.keksuccino.fancymenu.util.video.av1.Av1Tables;
import java.util.Base64;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/**
 * Quantizer_Matrix of the AV1 specification (section 9.5.3). Few videos use it, so it only gets unpacked when the first one does (when this class gets initialized).
 */
final class QuantizerMatrices {

    /** QM_TOTAL_SIZE: the number of values per level and plane type. */
    private static final int LENGTH = 3344;
    private static final int LEVELS = 15;
    /** Qm_Offset: where the matrix of every transform size starts. The sizes with 64 pixels use the matrices of the sizes with 32 pixels. */
    private static final short[] OFFSETS = {0, 16, 80, 336, 336, 1360, 1392, 1424, 1552, 1680, 2192, 336, 336, 2704, 2768, 2832, 3088, 1680, 2192};
    /**
     * Only the 32x32 and 16x32 matrices of all levels, luma before chroma. The 32x32 matrices are symmetric, so there are only the values up to the diagonal of every row.
     * Every byte is the difference to the byte before it, everything is compressed with deflate and encoded as Base64.
     */
    private static final String PACKED = "" +
            "eNrtfEmXJMeRnvkWEZlZ1d0gqeWoX6B/oaefoKcfoJOOuuow97nqpLlIF2keNW841HAWDlcAxNZAowGQIIml0fvetXR3rZkZEfN9Zh6RkVFZ1QCHnNF7o67qqvjM3D0i3N3MPjf3rH/TutYJvvkfFy" +
            "LOuRbAeb9sCaI/bQljCMe8cMmHeNRAJynEmPaaxvEyxMLv4FpQIOLa79WNuBaKVARfPAaSDpXpTl33MBRFuGnYKy6LEL+q63YgQItfLJfSNllSQVJO3j8r8lcXqNjE4CGLZUmZ8x8sl23bRB+KGFIF" +
            "WZVSSG+iaNvgdSAsKU9VicufqVhiRBO+qHxZhXKKe/xo0TRNi2eKyReFn6QwTXGGd/ubORS4p0/sBDxshRv4Lbzn9xcNnqZGh/iCDzkJeKJpnEL1Z4sWHVxLgeZC6cuIejM/TZPoy/89b/kIbeEKrR" +
            "erMIWqnBTJV/9z3i4Fz4G+84Wv/MRPULcq0wyPW/3JvF0I3yrhaRL/lXgx3DJu49km/+1UFtK4WkopXSVTmbotfG27bX8FrU3/bYuBryZFcakK/PdDJ96Vk1Rsl4p/irF27L1t9HYMEdi5AnjL9G+i" +
            "OHBMWxhm6N9Ecy6WMc0KdnN4WwIGoYhpWrTo0vhOyzmEUZoVaDmEq01MCfo4LUIbnFxr8BIV9Um8+PBB7VOaVsSYdl6u1S4V0wrjkHzj2/gecJpNeD8JdWivLV0sZjPIigaC+P5S8Gxbqdgq0MWxvr" +
            "Zsod8qiu2icZgh7y0alN0uyu2Ck73+cG64ulQKBj9cO8UDzi4V1eVqAWNZfnhaE5fllRIzwIVfZAw9BHX93kkd0tasnF0pI6zLv35Su3KrqK5sFWXZtMs3j5t2Mknb28WVMvnW/5C4KK+krddiUTTN" +
            "j46bZhpm0+Jb5dYkxfb/Hrd1FbYLPNJ3UKD+wVFbl3Hbv1Zsb0+msfxT6DHji8vhO/FbGPvvHskyTNJ0OtmuvoUZ8qdH7dJPw3a6XFyeXi7Sdw9lKVvymnxH/qX7127736vtw7Y9u9fXGD0f5xDgoq" +
            "bKeXQTfQUUixbmjgH1DpYhItF7H05qE+LLHfXiKO64gYmzdIjOhQOiNjog70J4XsOjtKb0Ibj9jF2kDL/34SBaClhehTuUNCbxKokP6TSawBY6kXu4XBVzsEPK5NESBmQF++re31MphLxDluPF76pY" +
            "2ASlVPAV/B3K8UyoQE3U7wTF7WVLDcqj86BiX5jmFjXwB+gyPh1k0EbH1m6qCrdx7EUXswaXLtxYCl8Mt9Ivr1WivqWEL6FUi2ejLkpCh/OGKIQx+iJrnbbreVf9Yn20/PkS4083FPHF2tEl/Y8vmF" +
            "f4blukwtFmg479bwS2zEFU7NzncECR45bQPfj60pfBs0sQAKi/Bdfm6VNSoCfx90Ip0nBSoQz0T/Ei1KPrOOHcLtvi5IpeQ9IB+iogDHFMEKrkBV4kBNVjfojbX2I4EofAo/ek3a8FPjiovkEDu7B3" +
            "eBTcz7Nz270lHE7JEObZo9C3Gm/gLuHDXbO7bKAv6Ft1LjxbNIwsiFHQYx7tzYHLkvdgMJBdYAaIWAaOX703r01fhobj+WRR+6BRKPAGzbM5cFHy27H+43kN9xhihf5DgfrJaSMpIYYEFMAcenDaNv" +
            "CclS9KmqNhV6RQwXnife+eMqyVjC0VeqUhxsO6KhQJXexunmr0wSggjqHDbwE7hKmEFyhhlTcVuxLjWSA+aHkppJKJfqXvDfkBwrnyg5qXnt3JIXO18gNMiaO25Rjj9gfKFODgvTeq4DkP0n6+Ljh/" +
            "nqGDFSCCBr/DVlpDCKRGFzpYpNsZo5tK4nBLHYQKgJIxBkz0gSQVv1HLzbVIMxAMP17WnQzFTBavLXS0O2GpwnCVRWu/Lo3hbYhx8wgzwX3QdRiLKeq+rvI2OfADaMoUJohjeNWfLMgbyA98LFzJwS" +
            "tLP4Pmh6bhdCxYZ4JxjhP88sVfLZQDCNkUOqxEexGhPlV4mL8wHW6FuYAAiQYnDt4fFMKX/0fJA24XeMPKVR63S2WZED98+b/msmyNH4Dq0DZg4HGCm26F5Kr/sSA/wJwojCG4iZvJTLbdzF3Gzap/" +
            "hyEDGym2qkIJwo8ZCTCdZ2AgdDqvE+ORZmQd4ISvI5gQT8uk+rcZxYHBMEq8dXjbqS+IYDYYoeDfpWkbppHG9wTODhRpUsQSfsV/qOboI8heQX5wHeZXlT4BJ/KDq8QVMdwWPMv12oVqGhQ38Gcf1M" +
            "5PpqFA+/AAofmwdg5xs5iUsRBPfgA8i+W0jFXdhvr6Uly1FSu8D+J3E68uOlyQgDTXFq2rZqnaxvuTH7w/N3wJNyQ/uH7aIt7HySVwGPRqePe0oX5yaVJMMbeaq8Al8GXF4t466TAGE/zgnRPwgSpu" +
            "bxWXywj7+OlJ06DvLqfZlUB+8PPjtpmE6QT0YQusqP1b8gO/nWZb6dtwAfXfARdxy19J21vVJBbfIz8oJulS+HYAw0jfB8akmkzwBq/FWfxzYDcNW/ESGOCllL4P/oDxv+y+Jf9C/pWb/YfWHAG/ED" +
            "5qxpB47EndJNMEcY0uHFxYNuov4MAXrdo6nL0YVcCoYjRO9NopIfBH6gEU4Puo0cqeQRtT5ICwZUx0yjL2DWd1TxicBjgNx56Stu2jORXP6i7AewvYqP+4Hgb9XPLRiAmo0JFewHLcQMpQdL9WV+81" +
            "CjHg67fzd1W+4gd8Z6/EgQpGQeMHWodcQALcHEmA6/gB6YoGewm3jAN0/CDke+GXhJsa5BvxHT8Iyg+88oOvjAG0LvMDNpdrQ3tjnR8oRdDaTtVKLvCsZAfKEVQjxhGg/14bwxSvBGuKHPPfCuKK6G" +
            "pRCcIX8GtFaxhzBfwALlOxV/1tONeA6WIYfYmQgffXd+BceuwT16M6oNQ/o6bldHOBM/EQMxDcUskZCLy8bLhAFXa5V36ATkkgEOR35AfPl3A/SQfWM37tKc43q12zD3svCuWKJAxuZ9k6eioUQXh2" +
            "NfiDw1qRIQE8GPxg2VAfNXyDR+0uGpdAicAYSBBkZ95KUjpAgtI04AuOoQmYPFqeAkcGFnQQ1PWzReYDiskP0PUZgzA0T+bw+hpbygAiJQ+IyQ+Shv/m4VyjgvIDvHZzD0tThPfApSEL3ENwQKwBP0" +
            "jKD8gH4KZDCUdPfnBb+QL5ARelIfMFx/gDkVe9MDYYP4h/eYYfwODVwAlIB7BMMBjdXPmB00wCYrcTuviXGAYvmlVwB8oPNK/g4nPlB8wsIKLGpxmhq8FfMl1QqJJHwJpAUIzpeFv9B++QBf6eeogs" +
            "YbT1xZcq0iyDYsTH+Gt1G8NiIBxfkAnkghBixoBDTt63BUBcSStI3dXFJrF3KE6vwkacNhvgsSewnV8oC0B0i5paIFkssBaH5vWeHzjmCdAKkwgI6K74MTkAZgA7BwOKKqAPrmJ6Jf1Q+QEeASGbZE" +
            "/pX4X1Ilg7icWSFh/IDxxjPMki4i2expV/QS2dE57FK1FM5Jb4mqF08WegD+oPCp0F5IlTN8EKkhwBrf1H8gOE91ReAt8M4WdcCyKcx3KbLC/8QjGIUUEciRlBKmIMa3hP40Ugw3C0offoZMjekmL/" +
            "vlPfQMbBHokfwNQxQ8Bep2Cz3l9nuqLDmGEfYZE3JU5Tn+AGPoTXnbKD0wwez7XXDZPBeXrZa+ADU3QF9QX4wUeG8bwgcuQHtRBPscj3qSE/cDJNxSwWM6yDGuYXiLdiOePypr626PC2K5smvI9ICL" +
            "wNxgC/1dYfwj+gs7bjZNsHOPd35lk/ueQr8IMPT9t2kopLYAR0YA78wfD0sgfhqAcYC4DWv3FiOM4uw+br5i3yBT+dpCugaDG0Pzlpm9JvxdksvQYXUP8M+hRn/jKTFJOY/kr5QZW2w2vhCob+r0/A" +
            "D6pUTcqt8nKcxh8cyxKzcJa2iu1qC/pj5QeX5DX5tvuOm/0n5QetsgPMhCV/+FOvgzbn2EO8NH9AByp9JkGtm154vrp0cGZtTiA4f5IBw6/PbMEQQqDRBc0uqP6A/qDtcfDPaRCacIgaHLx7oSYiIU" +
            "tAYMKe+QOrlSsqZ5DWgnsn3qlt6d+Haf1+WK8lBPK3e2jpgIE4KhN61OcPfCdkUBZ/v8sf5EivC3bEW1KKNhMT0YdW4hA5k0EqWktTaC32WbBAz4RE3SoFCIPsQlYasVjxg5D5gRYCo7414AduwA+y" +
            "+uaQHwTjF2IMQRN2P8DyeiaaQOBTyufwDhNOA2AayA1Eg5J0ED6Rd/iSuWMOCjD1d+AjYkteSezdPWCvXZOUaz4CFsWa7XA7ji+v+WrHyPScpFMXreg+TMzDmlfqZBjg3fMG8V6pBUqRH2BtW2omg6" +
            "xC+QH8iVI7540fSKU5K7BxV/sdYPgbHQen+YMWODKaCef3zkJaZgvowTGLmmfQF1zPwdeSUDzFzGdyGy4K5dt6ZwHXCrrAhaIwfzCnPrAJEJymBp9oEbgR70vqW+iZHyDDoL55jNiTWB76gEF9qHot" +
            "j5dsmkdzBiAyiMCMTHMfOJIfMEagAHEgP+CKF690G3zB+EGl/OAOMPkBM/zkB7c7flDQx3p3p+MHjAyVxL9Z5weNrh2MJVgaQZhHIAPwdAwt5wziwVGrIo66UgUSOsyql7QKvcYsfKneQzTKckEgll" +
            "tAPMQDGl1wjI2Ebo/+gPmFpNsTrnighEHYrNKNwt83CuF12cxQ6MM92JSJrBCJ3hcDGakHZf4rzQgMhEwYFZ+q62isOh6zVDoQPl0qye8Lky4yon3QyYMG+yxH9H53oalB17cTrEKmFGBsIegzI8oz" +
            "GcBMD0iF8YPoLc6rxmGZi5XGz5eWW0B7joMZyA4rbjTg1j/J5IELD9SDOZTgJKCLFR/shwsjAM76GRNBqSJmDwNw8dfMH+i2BohJngfcZ2AeASZT/GdyeRKOSbiEu4Y36OphMUUVtkmq3+GIOtwOGF" +
            "0V3uEgCjdnvBKE9zXrCFpW+S0sLcIHNGUhoQYGSf9Qs5SRFjQjfbmmlp4xvNonXJuwe/G8IUn7yxZkwvZtpvS14AfoxMIrTr79GPygYrcWrN9C7xy3XBLfF5T+45p4SnPD/erwIfhBFaah4P2wPlbs" +
            "Z4aLOn6w5NvMuD80C9xfUH8yS9wvQvv+Kv0J4nNVBbwP+AF6k/pqgv7A9MZUMDwFLuvm2jzjWbjExOm7wLhVmkzDZTjO5bXTjGeK3dvgC8TVVrgSwA/ePiUfoD5eBrFs31B+MIvTaboCN1a/edrWKU" +
            "49CMasAEH8EfgABidu+ytsMP0YmNmlqpwVaCD86Bj+AB0Qt9JWuRXjj08wXaayLVfkW/Jtmf6XVt2s8gOMPPlBcLUu7eKxkgLNIzCNCD+RNyNAvJpcx7tMFRir3MIWBbbay2TBW3TPbMEWjt4fDiDj" +
            "xjFX4FaTS0MJL2vzQ95W0HiqF1qkVWJguXX/XEVNl75nDPa7Riz6kMxQIfvmD3jZFYTmKV1HDrQrqXtam3nnwi6Lw8NOrsWVHbBOcA+WaxUs1usK9tFyVcV1TbGK+Ht13l8Qn9vxFuhdRyt6fqAPIZ" +
            "3yTuYHXgfH4nuwQnDRnVZ6fmBdyFJQ317jB1ZbNH+A/xj7v209/IqGaxIE+UJoqjouGpa/QqAvXIe9u8FNQ24YMF8C/V2EiOiYMOBeCnDgToM6GerlMYKXiG4tcLD8E2VYre4w0JPskZkyROloSHug" +
            "eRydX5Ez62XNbBQDi9OMwgvwhcgdCU07gB/UXMVy5SEspvmDZNxECcMu7LmgY8qEocPsfO6xKR9gqCFnAj/YWXLpWZBRoL3GPSF2yjCYCKmfwR8Qc3MafEEeL5hwrhgu0D9N/Wwuut7nOpIGBL3hwv" +
            "RP51wVMt77kgv1hxkzoJCQPFwYH1AMIqX8gAlbZpJR4UHPDxL5gdyd6+qUCWp4TfR/zw8SGF6Uuz0/YCPU9/yAX/Hv1vhBzi2qpYqmEegmut9+KboDiXGoW7tCxDmw0woay45MrNdB+YFj3oEz48D4" +
            "AVQl+ekeQ5jCQkgRdoiFhQ1DoA5DC5Az+PiIE1mXHAWHnKv1R+ZFLI563VVKt8yRdBU1MLv7RhpsZ43JMM6R8rNa6rNS96W5iaG4kMqlT82ptJ2cxxZAyxIIhdH7VYXACqBk7/dJw1yF00I17uriPJ" +
            "V3V5fKHdYapC4yU/Y2GQD9gfIDG1twAJJOmP0bWatLk0DqmFibDIM2+9OF7TfmHUadCRgRcoQZfcJ/bTUfAB+w5UgA3lL3zv2rmWPAv9rjKXG4qplozj/ihPiveWnFCLj+umWigUlACv8RLddxBk/c" +
            "FPU/0l1JOhdgDPOvGG2C6Sew61/pVjZTUMQpfEwWRvOEOUDfftzqfqMOBOt/BN8bQehpLlMXW8NJCdYEDV2vuRXGrTYtX38MfhDLlEq9fwgfEBcF6AWfL9UfwZ+gPOjO1DEDcbXDgbhYXl9g9qH8JM" +
            "zwvt6/AxsB2ci4AH/AtIAedMFtwQzeGWK0/wH8heFL6O/o3oY/CMAz0Avg5v1TaQxfcpd80b7F/cZEfJm4Jn8wPXCo4s9OpO7wZUyL18EfQhGrspymbXj6n4MvKGGapVk5C/EN8oOJbDlmEF5z1R/1" +
            "/EDjPQ3Y+6XXBduJ1z1Fd5qZAC90ONVX0LqZsV5mQ2ewWrRq1Rp4NLEgLoMutcA9bzZ2Unclk3KPo0bdjm6JsyV3rGbNPEDUda7D+sOM3/cS5i/VzLmMViaApvZXMo2Pukx9UUtj6dFejBo7LMpcg1" +
            "iLjLCQ72V/4PuiGoc7OqHPZ8kKk7usWIVzDfjSUwo9mtDdwSiFdw9zINdKuTW+GWnFwyE/yNWyzqlvawf8IG9BeI2j/l6fXTB+kLmN1gc/uKtq7oxJWGMIxg/8T1rHZQveka4myJdM5xcWnhngb3ZY" +
            "3UlwX3kuyFodFOrveK4SRM9iJDzaPZo6Nxw0zYG3JnZcVSpZ8o+BhRxN+8WTH0TmDZRAiG/3WZGJA+s+d1Dr/hYxc1ttxjoVOXOwLLXUhE27dh98QTcX8jQEH3Ca+LT6zS4CAoO7Dg+aeUZ7TlyKsb" +
            "xviGFWPFNCuiRP4E0ZCPTYhvgafKK1wMAtGgEhxLsb5oDVTxdM7UalC+jg9uEi6z2jla+fwB/QaYOTCDuGfCBjEpDm8Vy6eC8kDA/mtn9AOkGC8WCR+QAcOgiE6/kBwwfzN8C25KRPDML9CJe3sckP" +
            "7hk/KDI/CD89yw8si5BpAhOJdf5NgSYQhFsO+Uqpgl5krtBdy7EBp6mq+HwNyVH2IgAl5+LOCMtzOgin5QttLj4+I4HlqqhVUf5/b4NMHmfvMhCWkm5ulMp9pQ0qTipmFMX/354jl69qNbKxopLik3" +
            "M18oWdDGoGqkr/I1pfvUAn1xbaZiMxK0v9MmV450KtvL/M+wtJu7DIBSrNJ8E5/7GarqItuSTVu+a0WXmGVWZ57SzmF1vgKrT4eIQ/EZ0PRW6x+OUYM0FF07MWi09H+DcWMvicE7TI+mv4U77oNPcQ" +
            "fn80wr/kgmyqr08GlD4c4V+CL/CUpvYA8LURJn8AmuluHJ7n6gjz/ILimf4s3h3ha0zG8025g4P3fXuEr/E0yFT7kl/FWyP8/rzHl/BVvjnC5A/6JESXpXpjhN9ivtDw5axfw++AT+BNt9DeZTCE6o" +
            "97ftDYGQROh7n+lNrb2Bzm35pI4HpXlCnYVU8VZMUVbExJFmTAFoZIFpkPaGRC6eMRlpN1AeocnpEIaqmz0kaD1XyxQSYHTTblbtms8WFvo1RIJtSIQ9+GKnbOkct+Z/VhTYX/T87VyE6dDXcYp7P6" +
            "wQU6hqB15bCAe3ChdljZj3IIVPvXsXzGbHHZ6sINUcu03gS+NcI3vXqqVjEIwZ0Rvh/Uv5uXAX4wwk+IufFuMyw8G+HnTp9SCQKvdkf4sFaqkgmD+JcjzPwCnzOX97sjzP0IDQLWXf7ZCHM/Am+UVI" +
            "Lyj0f4Kf12qTWUMDwc4cfEFgR0B+fBCD9e6N5vlX2zvz/Cj+aKzanjue+N8MO5+nZz+KWEuyN8j+Eh9SEh3B3h+yt+QEl4vVUmsMYPMkswfpDzCOopasknl4wpkJ5mqmCXsuyvMb2O9ICpphPEUgva" +
            "CDNb4H2tWHbBEl3+ZaukUaN/JMtl9oF3ExJRZcO7mvvT8w1KVcHp9kzU1dIDPY83yGS38yV68iYwXRSkuK8nFZjt4hPasWBcPGxEN0MHhZWO3DE6geeOekRYi/Nw753aKgwUymF8uNlpclPcTEEV7i" +
            "l8npcwbU4VKgUteDoo+C+oa4fVnFIX3Y5BSKtb5djrFZlSSe4zzVi0vdaqUsuMV3X1YrX8d90EAulnAAxV8ZHTFZrqJr5KvxrgCgtpxY6rC2BfFr+2w20+ieHfWJTxTBsBp880FWW49EXxWd7KZraH" +
            "RzA+z0tTLiOgT19oba+YR0Fu6N0De5H6+NkIf86FIth5tPLxN9wfTknHg/i3DY/OMU9k+NdclPHoCs0L7X9KT5S4JOLzpfRr8AEeUy35vK5In9Cf8DAQDQj6T8kXuDOE/uLzfjTCn9J/8GAqKQfe/8" +
            "OaBzx42Fhx/GTZmh54Qj3LxxQrN2P/puv0H1oelAT9fZ0fTtGdqC2ZAl9bMNHF+ls6XteZ3s/6GbDyi6yfAn/CVXykfhv6SXF1hP+k4wc5laiZAKUK3i/sl1t4G6RwpFlFl7ccuGTrqIJdSputXLGe" +
            "KMhblt4pdRDLJ2B1t2jNajUF4ZQvWLbB1nVO5r0Fc4XMFo61iG5KiJ1uk16khThxlEackXH7ojWLDTnxnqlENvyhVA5qe5GBmM/Mve9s3FEF3pal3j034mA0oKugVfaHGvG25Ne6btdcRctHsrV+Xg" +
            "L3uo5XDHS8eNJVXGvTjvt50o7GDN53VbuHYhsPLlbLO3g5nwoLn3ATt+wIWSYE0d8dYB7NAB/QvXuxGODvAdM6rSuCf6iff/MdQwqP7MMo6uqpBz9IvHOjG1ve7xKL7kDo0+0pdjo3mGV5yWJ2VFHv" +
            "8HyEj1rJQ66OgvtYXcJBe/mA9hyM2dqmVd7kErvfPj+ro9FCV8Oe5xf0Ayw6BTkyqtc8EPW7dM3RDnmy/tMR3qE9M81NQgH8ZIAZB5/QShQX2h/KJ7g77SwSELdZz5D1mP6A+VbD4RH5hJY3zP2Nts" +
            "M+hIfU541p5tyfqJ7nBErNVD8Y4XfUSDfxg5xG6HhCTxR6pmBXshLqBoRlCdjZi5UCQzZvexWsKRysQzkSowM2LdCXL3MBzURpukcpRC/R7n6pmUNnWwxBHUfY2SCTfT3tpFKtq/cIT9uc8nRDqevF" +
            "feGgya6n5lR4iFPl/Y975ynkUfZDuomx0uCx4u3zVa7TWYOhE9uPW3qMqasYrGKikj9+e6FWbmRPc446/XlnqYnhr5SvXHaXkcd2Srk1wB74trMUr8/4Tj78Dj0PCci9s9gZYSClKeS+ZG5JfegxHw" +
            "36JA9sZ4smDiZWnMEPeXN7FcX3NMJ0b1XIXcXFCnNfBpHZK5NLcmuE73DrE69KgyW+ybwtTzRlfKvh81V8VL3frdpwJN2A/sYIQ4+3r0Ig3UD5Lw2zqxTfoH8xvVYyrF1dBeDPRvgG/Y3hCX98ZphD" +
            "pfiLpeFYGb7BD7PY/fgpD/ntCN9YrOO/NGOXtfNIzgL1Un8H8gP1vn7u82D5w/5KTjMFcB1XENuB4OKhdxT08K1k22PZ5To0vpAx/T39R2eUDIIypBBZoiQicwF1vrJGIwYyZiNWQnXt9PeHbTuS6o" +
            "2OusJtFjujP2QembN0pMGaf3GeQg5Whq1C02h7+12l1iLcQOU6XZsb9KvHAOdorC9VafSq+4G32rlQK3udOt81N9/f+qOWplkFyUb5QMz0rdODPFphfajHujYounAsj3EfrtParH8ywjv8bATsVT07" +
            "yu9y7SFBP0hHvO/Zvjc9yr/g6TfRjIJudL8c4WMecWOQyEvTI7Gu6ra/jjMDlRxsFuQLuhNg+pMRPm40OniXT+wedtib/qCxU/fcjKD+oNYP/nvdsID++Qi/UHstFPN591c4rnBSf6SY/ICuJpqT2x" +
            "nhvSVHrzAHTr0e0ks93iWfYHvJ8J7af6J/J31Ae+u410d7iE+MH+Qcwho/6H5lnjAgCgOmMKAKwg+QdFTCSU7d61kS/FysIVm2A2+BmXHaZSR0w7MnEAOBHBmHV+fE7kV/H0jOSpiI3/75BplYa9IL" +
            "o0aVAWvQFvUYS/A7ai594aAtRNiSFTcuOpCTZ3SrH6Yi8nEYTsMn7cqtWZWQNe5ZI92KSFW8M7kxScr9Jldr16pxkzW6+7q3yTbbsZIJKz3kZH5mrEXtmxer5Rf24vwAszAG3jOOyA8tEqcHPU6KH2" +
            "7Get6Yc+5x7hXVZ2xzwPATWREEzsknkucIMRyHYVpjp+9ij45XfDrGui4wP256dUQ2KMCPRvixeWp9d5Z/aDu1pfYl8L0RfqDYlfRidGyqF54dKhTfGWEMlihG5/B97upnA4lLxbcbdYyl9yX7z/SK" +
            "K8W3M3ZhiF3F+qAL8Z76E+onErhl1jRZXwlifrrV6w3fUYznB4HAd/pqhH+xxg9yJtEmsMvphLDIOSK3MBEMUSkDOYMLh6tLeGtnCzX0ieUYjN5BeLqGcl7fjJuV2t40DWcCMRDIUhcC2SHpHCCrWJ" +
            "mbs+g+3yAjt1gZn8/swg9YQ5Z6MYYxKuz1qY/btpe7jqJQdWhWv64ITqnGyrDXNL3KLLO7S7DZ/cJMXjpbG+rk5cCkXej1zgbhBR+yXdOqeWg0dX7vYrV8xiWKdxNn4dA/ZkLXY77ktRztE4Gn6JJG" +
            "T0f4CQoV9C165lD8M/0DOi52eId/O2eA9/SjcCQIloje10/J8bMyOtD+ecZGCMQf0Jh9RxDA2Ub42OXzizZ5/InkBEM+JHM0wqc8tMqesHnljT+4TCiEx2bW8KmOJm9hU/fYDutpbOf9Dkf4SPkCfa" +
            "12tiOfYIZSD014nrfMeq+sxr80+1X/xGF9bp8eNszhNftN+vkO7p/odj/rJw10+yP8vNYHUudFF/g869U/6yeA1vFnK35gneikX35nftD/7ogCkwb9lbT9VUcb8oqjHoKOOminZvLQhXGX6cMQ5+xD" +
            "V15XEOZCxPwP+zcctcNa7L+gOxdjWcctJPsr/cCs0YueS5jUZYaxQSwvs6cZyM1VvGx7+mHBnhk0vfPOuRrZXVGH3Fo0m4/idtvueXM1nYAaNJ1/OuAcykdcbpNK9/hCrTxre/Ij/bsF5V969csu6Q" +
            "v6hIhZPJGOABh+6qTHmD7Fs3Owfi5OYtrpDMn0afc8rFk+w67HPu1JRxiyfhP2hrnU2Mvhw9zuBmzBRGxEqbfgEux+8dk5OPZYvbcrvN2P3c3eLbzpH40wCSKnKnDk+6jeqR796dODEX6U/SJwIn7c" +
            "9LggY7o/xjaYvuAuCfDDZg1zC80wyhPfG+GHyic6HIuPe36wMv3VeSQn/eixW5Z5C8K7eX8ly2wfcLHhxGzZYs7hECh1MO7A70wedJzURk9HuPcHvnMQXaLerWaorwfm1o37coNMMttYsQt9iEwvOu" +
            "NQDrRiGGOxkoyVXOOpPdk8K3pK4ZRQZKqxWSPHA1KxUqnrG+kYvULHkpw7PEfpNSJdrJWjgbpdv6v2/S2StsjPCFpHKd9OOp8V0z64rtJNAKYrzmBdGpAgGKYhJnVK+ucvdkd4z1n5aBTKP884OHO9" +
            "L7xhn0/Rj/GB11wlR0HLHxnW19uEOUP50cgcyBBkLLQ4u7+cjPBpNza5P5c5IoVsFUuzTyMQmuRax3ObMMpZWOUk42BtKudcx41tsqsTN36h9dX/6OeA13GjCQ79YxusophD6A2/XMfhxQhnPdvjLc" +
            "PNi/hBnvnd754oDK5WVIGFhteympQD6mDevcs69FDGWJq12qtERdvHj45VrItkk6xLV6ya184+bUdFvYadg81iOU8uh1m+aj3k/8pA+ioy0BgL2aySi3TyUgbkQRO/+TH0nV501KIbNNXGrO0Jyzlq" +
            "ud0nSChPuFmHnTKEg26EiVHv8BvhIEdOVk8O/dfC3RRA/eM+WZXb+7pY7++Zb1xh/2p83Mce65/DHgdt/8Ur8Mt21XeU6fCwLURv6ndfgfcsMZxx1BxWj9Hmziuwllf2Vijeb/Ksoh7/d0b49jo/GF" +
            "p7v9/Y9GPUTSLfuH7azFeXMryWZccszPZ689TOPVyHMsbqqCWvSs09z3tn4ztDOT0r2igzd9PKSqC/+9y/G6xkLHWxQSznyWU5NrL+mReyxjX6aaaR6VyVXKTj36bKpGNwN9+97GmvXTGPXustHp2v" +
            "lgc6fzF3U6E32FWfEWy+oMieGCEQPYMgsv9KbHbdBel9tdNk98C9nr8Cv3Rdfa99f+AG/kv1F+PDDmcGcdLhzBhehefZr3T1F10wcfY8p6/Ay86evTEM/XCNyyGD/OIVeNHNgmBnKObdwCv2cvJK3O" +
            "T61if5L5j1fXo8wg/6wNnmHQR3AT/o5+fqang5IBBD4rBOHezxRlAGMzQ7o6FgnVL0Etkg2iiTWtbv51ZeYlzU/v7LesAfMo+z8vMV/apnSE2U7MJw+zrDSjZ1jtpRg51b5d8RO7hIKRdrEd/aDWqb" +
            "gLz/brvqI9+/Wr9CMye/ckOyHPTrN8VK3M7B/cB9Lez6Xly6wWiyvUHXq/6bYHv/Pnzo0rAPBF8T92l068/T3r3zJFmHnbFNxzD4tbCOJwfs2FJq5jUhPex2mskGgA9egQ/bvn3+pRrwCTn3XztyA6" +
            "7pLmR11ZGJlU/pItpypeCfTlpDMoKycCuiqJvb88Eeh/XGkRtJnKYoRiLZJOM29crec1TvqUQ/GZxF4NPRHO0M+Tz5+Yo8vcb+ILu33nJd32u5et12CwZZdXQ3yZYXKeVibeY4q53j4V0Jn9qH2Gy1" +
            "EDIfMF8RY4+D6jmf9g0H9/Wx+h6yEu7671uCN7rcqPIHHrjLD/Eq/HyIHfnBqn3iFzYHgs/2+Cp8kNvrOuTQTCVnX0SOVli+Dj6Rla/VKSe9K9A7nfZ5OLvfySvwfOUP/GAh3Pub2k7G9TdZfj3cD/" +
            "LToT9Y8YMuAeBk8Ht1MbgaXq5dr4M1GnEWDpnFGXZxlmFsYBn9/N4kk3aDbI2DDKRyRpztqt4oX6ck64oLNAOVO/OzXu8dt1Z7vc3emeRAtBx0/1CZneTiYrWctmv39PX6I7h6bVCJnfxBsTtvWtjF" +
            "74y7MXXrXbzCbjjm/cj9zjgP/AqbYLnGbuwQnxswnMWr8RojWriBixf9dNHgfqvp4dyqvSE+vYAfnEsYhubck4YhbcgZwVF2cTiRBsvf7k+4rs0zt1wfKNcxjKFENog2ymTh1kw+v/3crZmhyznyk5" +
            "GJddH1yA37vutCT0pyjuICjWauhmQ3P4L+OnYyfAu3iu99SFmnyX39IVcZzrvuTq9Qy37bpRWUK8VDGWIfDrse1PWt63HW+98HtuCl7fsD1wUvP8Qu6903xYe517v2NuDh/WyTbPU87uAb4kO31l7m" +
            "D937DnEY8ItO/83xSWf4hl03l32e3PN+rrucqVrH+xv8gWtl+PnGFfds15f7q9A74AprZGGdLazThTV4Bp8VbJBsEm2UjbzRxdIz3EVGxy/kFczlfAJzAY85J6ptIDAXKl+hlfZC7XqqcXC65Oym0W" +
            "AiuAu69AwP/H8bD6LbHwCPpsp4gmzIq62n0da56x8GfxN+8M3+tRdNjNG8GfEDe1A3srozkk2ijbK15P/mwXLn3doNuOymRrhmF3fWtPTkw/xcjVygulB3sfIV2i4/Nnq1nnvISTt8M+fnchH2bg0j" +
            "CJ0OMI+pDrB+APMfBbvV85yM8LEbYu+O3WCbhn8G/PeMjweLsnx/N3he6N2wvDsZrE/78gN89HvGg/vr8xz8A/2BWztm0Mp55w9GaAzP4LOCDZJNoo0yaTfIzpOeJz5XPjyi+bU1F6ku1F2sfIX2Ve" +
            "pzCMTv/9/6MI9G9BvwyH+G+KK4+g/G/1jj/8/0X3u+5bVyoe5i5e+qzX/b5gIr/f/z4Z/o3zjx/fXi5ig/ehav5alfjf8ebluiLw==";
    private static final byte[] VALUES = unpack();

    private QuantizerMatrices() {
    }

    /**
     * Array index in {@link #values()} of the first value of a matrix. It has one value per coefficient, row by row, at most 32 per row and column.
     *
     * @param level SegQMLevel, 0 to 14.
     */
    static int offset(int level, boolean chroma, int txSize) {
        return (((level * 2) + (chroma ? 1 : 0)) * LENGTH) + OFFSETS[txSize];
    }

    /**
     * All matrices, as unsigned bytes. Read-only.
     */
    static byte[] values() {
        return VALUES;
    }

    private static byte[] unpack() {
        byte[] packed = new byte[LEVELS * 2 * (((32 * 33) / 2) + (16 * 32))];
        Inflater inflater = new Inflater();
        try {
            inflater.setInput(Base64.getDecoder().decode(PACKED));
            inflater.inflate(packed);
        } catch (DataFormatException ex) {
            throw new IllegalStateException(ex);
        } finally {
            inflater.end();
        }
        for (int i = 1; i < packed.length; i++) {
            packed[i] += packed[i - 1];
        }
        byte[] values = new byte[LEVELS * 2 * LENGTH];
        byte[] square = new byte[32 * 32];
        int position = 0;
        for (int matrix = 0; matrix < LEVELS * 2; matrix++) {
            for (int row = 0; row < 32; row++) {
                for (int column = 0; column <= row; column++) {
                    byte value = packed[position++];
                    square[(row * 32) + column] = value;
                    square[(column * 32) + row] = value;
                }
            }
            for (int txSize = 0; txSize < OFFSETS.length; txSize++) {
                subsample(square, packed, position, txSize, values, (matrix * LENGTH) + OFFSETS[txSize]);
            }
            position += 16 * 32;
        }
        return values;
    }

    /**
     * Derives the matrix of a transform size (section 9.5.2) from the 32x32 matrix or the 16x32 matrix. The 32x16 matrix is the transposed 16x32 matrix.
     */
    private static void subsample(byte[] square, byte[] tall, int tallOffset, int txSize, byte[] target, int offset) {
        int width = Av1Tables.TX_WIDTH[txSize];
        int height = Av1Tables.TX_HEIGHT[txSize];
        if ((width > 32) || (height > 32)) return;
        int stepX = ((width >= height) ? 32 : 16) / width;
        int stepY = ((height >= width) ? 32 : 16) / height;
        for (int y = 0; y < height; y++) {
            int row = (y * stepY) + ((stepY - 1) / 2);
            for (int x = 0; x < width; x++) {
                int column = (x * stepX) + ((stepX - 1) / 2);
                byte value;
                if (width == height) {
                    value = square[(row * 32) + column];
                } else {
                    value = (width < height) ? tall[tallOffset + (row * 16) + column] : tall[tallOffset + (column * 16) + row];
                }
                target[offset + (y * width) + x] = value;
            }
        }
    }

}
