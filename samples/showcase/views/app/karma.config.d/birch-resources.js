// Serve the generated assets at the same relative URLs as the web distribution.
config.files.push({ pattern: "kotlin/birch-resources/**/*", included: false, served: true, watched: false });
config.proxies["/birch-resources/"] = "/base/kotlin/birch-resources/";
