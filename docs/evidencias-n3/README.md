# Evidências dos benchmarks

Relatórios de execuções locais da equipe em 30/11/2026. Os oito testes IPv4 integram a [consolidação](../resultados-benchmark-n3.md); os dois via localhost são históricos, excluídos dos totais por interferência do cliente Python.

Sete relatórios preservam os bytes originais. Nos três relatórios monitorados, as cópias públicas foram sanitizadas exclusivamente pela remoção dos campos `Container` e `ID` das amostras de Docker. As métricas, nomes de serviços, horários, resultados HTTP, status, eventos, backlog e demais campos foram preservados. Os relatórios brutos monitorados devem ser mantidos localmente pela equipe, fora do repositório público. A sanitização não altera os resultados do benchmark.

Os hashes abaixo correspondem **aos arquivos públicos desta pasta**, não aos relatórios brutos quando sanitizados. A regra específica em `.gitattributes` preserva os bytes desses JSONs em checkouts Git, inclusive no Windows. A exceção em `.gitignore` permite versionar as evidências desta pasta sem incluir relatórios locais gerados por novos testes.

| Arquivo | Versão pública | SHA-256 |
|---|---|---|
| [carga-n3-ipv4.json](carga-n3-ipv4.json) | Original (bytes preservados) | `784c57701b2093e8063eaf36dccee3cf34571b1543ef2a5e1a51c553f49c0c83` |
| [carga-n3-estresse-ipv4.json](carga-n3-estresse-ipv4.json) | Original (bytes preservados) | `abaa0aa14f01cb29d75fa4d2ba4c69ac217684cd588b0aaadd2412437e8437b9` |
| [carga-n3-intensivo-ipv4.json](carga-n3-intensivo-ipv4.json) | Original (bytes preservados) | `f0c1daba7d16d153a69c9e65f9f0f9e4485523b23b18b245c0293b8e80c78120` |
| [carga-n3-otimizado-1000-64.json](carga-n3-otimizado-1000-64.json) | Original (bytes preservados) | `cea16a4262003e447125581eaaf50e6f07b2c59f8156ea99b1ae67d86325a494` |
| [carga-n3-extremo-5000-32.json](carga-n3-extremo-5000-32.json) | Original (bytes preservados) | `6da4313eb1477728c26425d351b32fc9208f74f4292a2eff4e00c8b1a22dad42` |
| [carga-n3-saturacao-128.json](carga-n3-saturacao-128.json) | Sanitizada | `0395e5c552ef9d33a32b36647b8d0ab2d495010e6d0fb304e862eba3a3e8a594` |
| [carga-n3-saturacao-256.json](carga-n3-saturacao-256.json) | Sanitizada | `f2fe96a644004509aa8ed60598ab2bf201d548fe9443947c3d28571c012fd278` |
| [carga-n3-extremo-final-5000-256.json](carga-n3-extremo-final-5000-256.json) | Sanitizada | `7ea480cb9aff47f419bc25844b50205c20f6750ec8d4fcd65676671e07e3088d` |
| [carga-n3.json](carga-n3.json) | Original (bytes preservados) | `87a16ab39f09aed442ebb6d6b5c03c8401effa360f6f6a85f529e85ea29f6587` |
| [carga-n3-estresse.json](carga-n3-estresse.json) | Original (bytes preservados) | `830065c00ca8d59964a86f34713efe785b46d6dce4832b51e13c38268fbd281e` |

Para conferir um arquivo no PowerShell, na raiz do repositório:

```powershell
Get-FileHash -Algorithm SHA256 docs/evidencias-n3/carga-n3-extremo-final-5000-256.json
```

Compare o resultado com o hash correspondente da tabela (maiúsculas e minúsculas não alteram o valor hexadecimal). As evidências registram testes locais e não constituem garantia de capacidade de produção.
